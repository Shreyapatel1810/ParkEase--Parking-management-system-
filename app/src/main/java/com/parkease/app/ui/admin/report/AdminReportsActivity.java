package com.parkease.app.ui.admin.report;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.pdf.PdfDocument;
import android.net.Uri;
import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import com.github.mikephil.charting.charts.BarChart;
import com.github.mikephil.charting.charts.PieChart;
import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.data.PieData;
import com.github.mikephil.charting.data.PieDataSet;
import com.github.mikephil.charting.data.PieEntry;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.card.MaterialCardView;
import com.google.android.material.snackbar.Snackbar;
import com.parkease.app.R;
import com.parkease.app.databinding.ActivityAdminReportsBinding;
import com.parkease.app.models.AnalyticsReport;
import com.parkease.app.models.User;
import com.parkease.app.repository.AnalyticsRepository;
import com.parkease.app.repository.DataCallback;
import com.parkease.app.ui.admin.BaseAdminActivity;
import com.parkease.app.utils.FormatUtils;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;

/** Step 19 – admin analytics and exportable date-filtered reports. */
public class AdminReportsActivity extends BaseAdminActivity {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd MMM yyyy", Locale.getDefault());

    private ActivityAdminReportsBinding binding;
    private AnalyticsRepository repository;
    private LocalDate startDate = LocalDate.now().minusDays(29);
    private LocalDate endDate = LocalDate.now();
    private AnalyticsReport report;
    private TextView rangeLabel;
    private TextView loadingLabel;
    private MaterialButton startDateButton;
    private MaterialButton endDateButton;
    private String pendingExportMime;
    private final ActivityResultLauncher<Intent> exportLauncher =
            registerForActivityResult(new ActivityResultContracts.StartActivityForResult(), result -> {
                if (result.getResultCode() != RESULT_OK || result.getData() == null
                        || result.getData().getData() == null) return;
                Uri uri = result.getData().getData();
                try {
                    if ("application/pdf".equals(pendingExportMime)) writePdf(uri);
                    else writeCsv(uri);
                    Snackbar.make(binding.getRoot(), "Report exported successfully", Snackbar.LENGTH_LONG).show();
                } catch (IOException e) {
                    Snackbar.make(binding.getRoot(), "Could not export report: " + e.getMessage(),
                            Snackbar.LENGTH_LONG).show();
                }
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (denied()) return;
        binding = ActivityAdminReportsBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        repository = new AnalyticsRepository(this);
        applyNavigationBarPadding(binding.scroll);
        setupHeader(binding.header, "Analytics & Reports", "Parking performance from live records", true);
        buildFiltersAndActions();
    }

    @Override
    protected void onAdminVerified(@NonNull User admin) {
        loadReport();
    }

    private void buildFiltersAndActions() {
        LinearLayout content = binding.reportContent;
        LinearLayout filters = row();
        startDateButton = button("");
        endDateButton = button("");
        startDateButton.setOnClickListener(v -> chooseDate(true));
        endDateButton.setOnClickListener(v -> chooseDate(false));
        filters.addView(startDateButton, weightedParams(1, dp(8)));
        filters.addView(endDateButton, weightedParams(1, 0));
        content.addView(filters, marginParams(0, dp(16), 0, 0));

        rangeLabel = textView(13, R.color.text_secondary, false);
        content.addView(rangeLabel, marginParams(0, dp(6), 0, 0));
        loadingLabel = textView(14, R.color.text_secondary, false);
        loadingLabel.setText("Loading report data…");
        content.addView(loadingLabel, marginParams(0, dp(8), 0, 0));

        LinearLayout actions = row();
        MaterialButton csv = button("Export CSV");
        MaterialButton pdf = button("Export PDF");
        csv.setOnClickListener(v -> createExport("text/csv", "ParkEase-report.csv"));
        pdf.setOnClickListener(v -> createExport("application/pdf", "ParkEase-report.pdf"));
        actions.addView(csv, weightedParams(1, dp(8)));
        actions.addView(pdf, weightedParams(1, 0));
        content.addView(actions, marginParams(0, dp(12), 0, dp(8)));
        updateDateButtons();
    }

    private void chooseDate(boolean isStart) {
        LocalDate selected = isStart ? startDate : endDate;
        DatePickerDialog picker = new DatePickerDialog(this, (view, year, month, day) -> {
            LocalDate candidate = LocalDate.of(year, month + 1, day);
            if (isStart) startDate = candidate;
            else endDate = candidate;
            if (startDate.isAfter(endDate)) {
                if (isStart) endDate = startDate;
                else startDate = endDate;
            }
            updateDateButtons();
            loadReport();
        }, selected.getYear(), selected.getMonthValue() - 1, selected.getDayOfMonth());
        picker.show();
    }

    private void updateDateButtons() {
        startDateButton.setText("From  " + startDate.format(DATE_FORMAT));
        endDateButton.setText("To  " + endDate.format(DATE_FORMAT));
        rangeLabel.setText("Selected range: " + startDate.format(DATE_FORMAT)
                + " – " + endDate.format(DATE_FORMAT));
    }

    private void loadReport() {
        if (repository == null || binding == null) return;
        loadingLabel.setVisibility(View.VISIBLE);
        loadingLabel.setText("Loading report data…");
        repository.load(startDate, endDate, new DataCallback<AnalyticsReport>() {
            @Override
            public void onSuccess(AnalyticsReport value) {
                if (isFinishing()) return;
                report = value;
                loadingLabel.setVisibility(View.GONE);
                render(value);
            }

            @Override
            public void onError(@NonNull String message) {
                if (isFinishing()) return;
                loadingLabel.setVisibility(View.VISIBLE);
                loadingLabel.setText(message);
                Snackbar.make(binding.getRoot(), message, Snackbar.LENGTH_LONG)
                        .setAction("Retry", v -> loadReport()).show();
            }
        });
    }

    private void render(@NonNull AnalyticsReport value) {
        LinearLayout content = binding.reportContent;
        while (content.getChildCount() > 4) content.removeViewAt(content.getChildCount() - 1);

        addSectionTitle("Summary");
        addMetricRow("Daily revenue", FormatUtils.money(value.dailyRevenue),
                "Weekly revenue", FormatUtils.money(value.weeklyRevenue));
        addMetricRow("Monthly revenue", FormatUtils.money(value.monthlyRevenue),
                "Total bookings", String.valueOf(value.totalBookings));
        addMetricRow("Completed bookings", String.valueOf(value.completedBookings),
                "Cancelled bookings", String.valueOf(value.cancelledBookings));
        addMetricRow("Parking occupancy", value.occupancyPercent + "%",
                "Vehicle types", String.valueOf(value.vehicleTypes.size()));

        addSectionTitle("Daily revenue");
        BarChart revenueChart = new BarChart(this);
        revenueChart.setContentDescription("Daily revenue in the selected date range");
        if (!value.dailyRevenues.isEmpty()) {
            ArrayList<BarEntry> entries = new ArrayList<>();
            ArrayList<String> labels = new ArrayList<>();
            for (int i = 0; i < value.dailyRevenues.size(); i++) {
                AnalyticsReport.DailyRevenue day = value.dailyRevenues.get(i);
                entries.add(new BarEntry(i, (float) day.revenue));
                labels.add(day.date.format(DateTimeFormatter.ofPattern("dd/MM", Locale.getDefault())));
            }
            BarDataSet dataSet = new BarDataSet(entries, "Revenue");
            dataSet.setColor(color(R.color.brand_secondary));
            dataSet.setDrawValues(false);
            revenueChart.setData(new BarData(dataSet));
            revenueChart.getXAxis().setValueFormatter(new IndexAxisValueFormatter(labels));
            revenueChart.getXAxis().setPosition(XAxis.XAxisPosition.BOTTOM);
            revenueChart.getXAxis().setGranularity(1f);
            revenueChart.getXAxis().setLabelRotationAngle(-35f);
            revenueChart.getXAxis().setLabelCount(Math.min(7, labels.size()));
            revenueChart.getAxisRight().setEnabled(false);
            revenueChart.getAxisLeft().setTextColor(color(R.color.text_secondary));
            revenueChart.getXAxis().setTextColor(color(R.color.text_secondary));
            revenueChart.getDescription().setEnabled(false);
            revenueChart.getLegend().setEnabled(false);
            revenueChart.setScaleEnabled(false);
            revenueChart.setNoDataText("No revenue records in this range");
            revenueChart.invalidate();
        }
        addChartCard(revenueChart, 240);

        addSectionTitle("Popular parking locations");
        if (value.popularLocations.isEmpty()) {
            addMessageCard("No bookings in the selected date range");
        } else {
            BarChart locationChart = new BarChart(this);
            ArrayList<BarEntry> entries = new ArrayList<>();
            ArrayList<String> labels = new ArrayList<>();
            for (int i = 0; i < value.popularLocations.size(); i++) {
                AnalyticsReport.LocationCount location = value.popularLocations.get(i);
                entries.add(new BarEntry(i, location.bookings));
                labels.add(location.name);
            }
            BarDataSet dataSet = new BarDataSet(entries, "Bookings");
            dataSet.setColor(color(R.color.navy_700));
            dataSet.setDrawValues(true);
            locationChart.setData(new BarData(dataSet));
            locationChart.getXAxis().setValueFormatter(new IndexAxisValueFormatter(labels));
            locationChart.getXAxis().setPosition(XAxis.XAxisPosition.BOTTOM);
            locationChart.getXAxis().setGranularity(1f);
            locationChart.getXAxis().setLabelRotationAngle(-25f);
            locationChart.getAxisRight().setEnabled(false);
            locationChart.getDescription().setEnabled(false);
            locationChart.getLegend().setEnabled(false);
            locationChart.setScaleEnabled(false);
            addChartCard(locationChart, 230);
        }

        addSectionTitle("Vehicle-type distribution");
        if (value.vehicleTypes.isEmpty()) {
            addMessageCard("No vehicle records in the selected date range");
        } else {
            PieChart vehicleChart = new PieChart(this);
            ArrayList<PieEntry> entries = new ArrayList<>();
            ArrayList<Integer> colors = new ArrayList<>();
            int[] palette = {R.color.brand_secondary, R.color.navy_700, R.color.amber_500, R.color.slot_maintenance};
            int colorIndex = 0;
            for (Map.Entry<String, Integer> item : value.vehicleTypes.entrySet()) {
                entries.add(new PieEntry(item.getValue(), item.getKey()));
                colors.add(color(palette[colorIndex++ % palette.length]));
            }
            PieDataSet dataSet = new PieDataSet(entries, "");
            dataSet.setColors(colors);
            dataSet.setValueTextColor(color(R.color.text_primary));
            vehicleChart.setData(new PieData(dataSet));
            vehicleChart.getDescription().setEnabled(false);
            vehicleChart.setDrawEntryLabels(false);
            vehicleChart.getLegend().setTextColor(color(R.color.text_secondary));
            vehicleChart.getLegend().setWordWrapEnabled(true);
            addChartCard(vehicleChart, 250);
        }
    }

    private void addMetricRow(@NonNull String firstLabel, @NonNull String firstValue,
                              @NonNull String secondLabel, @NonNull String secondValue) {
        LinearLayout row = row();
        row.addView(metricCard(firstLabel, firstValue), weightedParams(1, dp(8)));
        row.addView(metricCard(secondLabel, secondValue), weightedParams(1, 0));
        binding.reportContent.addView(row, marginParams(0, dp(8), 0, 0));
    }

    private View metricCard(@NonNull String label, @NonNull String value) {
        MaterialCardView card = card();
        LinearLayout box = new LinearLayout(this);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setPadding(dp(16), dp(14), dp(16), dp(14));
        TextView valueView = textView(20, R.color.text_primary, true);
        valueView.setText(value);
        TextView labelView = textView(12, R.color.text_secondary, false);
        labelView.setText(label);
        box.addView(valueView);
        box.addView(labelView, marginParams(0, dp(4), 0, 0));
        card.addView(box);
        return card;
    }

    private void addSectionTitle(@NonNull String title) {
        TextView view = textView(16, R.color.text_primary, true);
        view.setText(title);
        binding.reportContent.addView(view, marginParams(0, dp(20), 0, dp(8)));
    }

    private void addChartCard(@NonNull View chart, int heightDp) {
        MaterialCardView card = card();
        card.addView(chart, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(heightDp)));
        binding.reportContent.addView(card, marginParams(0, 0, 0, dp(4)));
    }

    private void addMessageCard(@NonNull String message) {
        TextView label = textView(14, R.color.text_secondary, false);
        label.setText(message);
        MaterialCardView card = card();
        card.addView(label, new ViewGroup.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        label.setPadding(dp(16), dp(18), dp(16), dp(18));
        binding.reportContent.addView(card);
    }

    private void createExport(@NonNull String mimeType, @NonNull String fileName) {
        if (report == null) {
            Snackbar.make(binding.getRoot(), "Load report data before exporting", Snackbar.LENGTH_SHORT).show();
            return;
        }
        Intent intent = new Intent(Intent.ACTION_CREATE_DOCUMENT);
        intent.addCategory(Intent.CATEGORY_OPENABLE);
        intent.setType(mimeType);
        intent.putExtra(Intent.EXTRA_TITLE, fileName);
        pendingExportMime = mimeType;
        exportLauncher.launch(intent);
    }

    private void writeCsv(@NonNull Uri uri) throws IOException {
        AnalyticsReport value = requireReport();
        StringBuilder csv = new StringBuilder("ParkEase Analytics Report\n");
        csv.append("From,").append(csvCell(value.startDate.toString())).append('\n');
        csv.append("To,").append(csvCell(value.endDate.toString())).append("\n\n");
        csv.append("Metric,Value\n");
        csv.append("Daily revenue,").append(value.dailyRevenue).append('\n');
        csv.append("Weekly revenue,").append(value.weeklyRevenue).append('\n');
        csv.append("Monthly revenue,").append(value.monthlyRevenue).append('\n');
        csv.append("Total bookings,").append(value.totalBookings).append('\n');
        csv.append("Completed bookings,").append(value.completedBookings).append('\n');
        csv.append("Cancelled bookings,").append(value.cancelledBookings).append('\n');
        csv.append("Parking occupancy percent,").append(value.occupancyPercent).append("\n\n");
        csv.append("Popular location,Bookings\n");
        for (AnalyticsReport.LocationCount location : value.popularLocations) {
            csv.append(csvCell(location.name)).append(',').append(location.bookings).append('\n');
        }
        csv.append("\nVehicle type,Bookings\n");
        for (Map.Entry<String, Integer> item : value.vehicleTypes.entrySet()) {
            csv.append(csvCell(item.getKey())).append(',').append(item.getValue()).append('\n');
        }
        csv.append("\nDate,Revenue\n");
        for (AnalyticsReport.DailyRevenue day : value.dailyRevenues) {
            csv.append(day.date).append(',').append(day.revenue).append('\n');
        }
        try (OutputStream output = getContentResolver().openOutputStream(uri)) {
            if (output == null) throw new IOException("Unable to open the selected destination");
            output.write(csv.toString().getBytes(StandardCharsets.UTF_8));
        }
    }

    private void writePdf(@NonNull Uri uri) throws IOException {
        AnalyticsReport value = requireReport();
        PdfDocument document = new PdfDocument();
        PdfDocument.Page page = document.startPage(new PdfDocument.PageInfo.Builder(595, 842, 1).create());
        Canvas canvas = page.getCanvas();
        Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        paint.setColor(color(R.color.navy_800));
        paint.setTextSize(22);
        paint.setFakeBoldText(true);
        canvas.drawText("ParkEase Analytics Report", 40, 54, paint);
        paint.setTextSize(12);
        paint.setFakeBoldText(false);
        paint.setColor(color(R.color.text_secondary));
        canvas.drawText("Date range: " + value.startDate.format(DATE_FORMAT) + " to "
                + value.endDate.format(DATE_FORMAT), 40, 78, paint);
        paint.setColor(color(R.color.text_primary));
        paint.setTextSize(15);
        int y = 122;
        y = drawPdfLine(canvas, paint, "Daily revenue: " + FormatUtils.money(value.dailyRevenue), y);
        y = drawPdfLine(canvas, paint, "Weekly revenue: " + FormatUtils.money(value.weeklyRevenue), y);
        y = drawPdfLine(canvas, paint, "Monthly revenue: " + FormatUtils.money(value.monthlyRevenue), y);
        y = drawPdfLine(canvas, paint, "Total bookings: " + value.totalBookings, y);
        y = drawPdfLine(canvas, paint, "Completed bookings: " + value.completedBookings, y);
        y = drawPdfLine(canvas, paint, "Cancelled bookings: " + value.cancelledBookings, y);
        y = drawPdfLine(canvas, paint, "Parking occupancy: " + value.occupancyPercent + "%", y);
        y += 14;
        paint.setFakeBoldText(true);
        y = drawPdfLine(canvas, paint, "Popular locations", y);
        paint.setFakeBoldText(false);
        for (AnalyticsReport.LocationCount location : value.popularLocations) {
            y = drawPdfLine(canvas, paint, location.name + " — " + location.bookings + " bookings", y);
        }
        y += 14;
        paint.setFakeBoldText(true);
        y = drawPdfLine(canvas, paint, "Vehicle-type distribution", y);
        paint.setFakeBoldText(false);
        for (Map.Entry<String, Integer> item : value.vehicleTypes.entrySet()) {
            y = drawPdfLine(canvas, paint, item.getKey() + " — " + item.getValue(), y);
        }
        document.finishPage(page);
        try (OutputStream output = getContentResolver().openOutputStream(uri)) {
            if (output == null) throw new IOException("Unable to open the selected destination");
            document.writeTo(output);
        } finally {
            document.close();
        }
    }

    private int drawPdfLine(@NonNull Canvas canvas, @NonNull Paint paint,
                            @NonNull String text, int y) {
        canvas.drawText(text, 40, y, paint);
        return y + 26;
    }

    @NonNull
    private AnalyticsReport requireReport() throws IOException {
        if (report == null) throw new IOException("Report data is not available");
        return report;
    }

    @NonNull
    private static String csvCell(@NonNull String value) {
        return "\"" + value.replace("\"", "\"\"") + "\"";
    }

    private MaterialCardView card() {
        MaterialCardView card = new MaterialCardView(this);
        card.setCardBackgroundColor(color(R.color.bg_card));
        card.setRadius(dp(16));
        card.setCardElevation(dp(2));
        return card;
    }

    private MaterialButton button(@NonNull String label) {
        MaterialButton button = new MaterialButton(this);
        button.setText(label);
        button.setTextSize(12);
        button.setMinHeight(dp(44));
        button.setInsetTop(0);
        button.setInsetBottom(0);
        return button;
    }

    private TextView textView(int sizeSp, int colorResource, boolean bold) {
        TextView view = new TextView(this);
        view.setTextSize(sizeSp);
        view.setTextColor(color(colorResource));
        if (bold) view.setTypeface(view.getTypeface(), android.graphics.Typeface.BOLD);
        return view;
    }

    private LinearLayout row() {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        return row;
    }

    private LinearLayout.LayoutParams weightedParams(float weight, int marginEnd) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0,
                ViewGroup.LayoutParams.WRAP_CONTENT, weight);
        params.setMarginEnd(marginEnd);
        return params;
    }

    private LinearLayout.LayoutParams marginParams(int start, int top, int end, int bottom) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.setMargins(start, top, end, bottom);
        return params;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private int color(int resource) {
        return ContextCompat.getColor(this, resource);
    }
}
