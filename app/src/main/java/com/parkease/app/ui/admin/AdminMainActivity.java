package com.parkease.app.ui.admin;

import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.view.MenuItem;
import android.view.View;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.ColorRes;
import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;
import androidx.core.view.GravityCompat;

import com.github.mikephil.charting.components.XAxis;
import com.github.mikephil.charting.data.BarData;
import com.github.mikephil.charting.data.BarDataSet;
import com.github.mikephil.charting.data.BarEntry;
import com.github.mikephil.charting.data.PieData;
import com.github.mikephil.charting.data.PieDataSet;
import com.github.mikephil.charting.data.PieEntry;
import com.github.mikephil.charting.formatter.IndexAxisValueFormatter;
import com.github.mikephil.charting.formatter.ValueFormatter;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.snackbar.Snackbar;
import com.parkease.app.R;
import com.parkease.app.adapters.AdminActivityAdapter;
import com.parkease.app.adapters.AdminBookingAdapter;
import com.parkease.app.adapters.SpaceItemDecoration;
import com.parkease.app.databinding.ActivityAdminMainBinding;
import com.parkease.app.databinding.NavHeaderAdminBinding;
import com.parkease.app.models.AdminActivity;
import com.parkease.app.models.DashboardStats;
import com.parkease.app.models.ParkingLocation;
import com.parkease.app.models.User;
import com.parkease.app.repository.AdminDashboardRepository;
import com.parkease.app.repository.AdminLocationRepository;
import com.parkease.app.repository.AuthRepository;
import com.parkease.app.repository.DataCallback;
import com.parkease.app.repository.SampleDataSeeder;
import com.parkease.app.repository.Subscription;
import com.parkease.app.ui.admin.booking.AdminBookingDetailActivity;
import com.parkease.app.ui.admin.booking.AdminBookingsActivity;
import com.parkease.app.ui.admin.location.AdminLocationEditActivity;
import com.parkease.app.ui.admin.location.AdminLocationsActivity;
import com.parkease.app.ui.admin.scan.ScanTicketActivity;
import com.parkease.app.ui.admin.slot.AdminSlotsActivity;
import com.parkease.app.ui.admin.user.AdminUserDetailActivity;
import com.parkease.app.ui.admin.user.AdminUsersActivity;
import com.parkease.app.ui.common.AppNavigator;
import com.parkease.app.ui.common.LogoutHelper;
import com.parkease.app.ui.profile.ProfileActivity;
import com.parkease.app.utils.FormatUtils;
import com.parkease.app.utils.ImageUtils;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * STEP 15 – ParkEase admin dashboard.
 *
 * Opens only after {@link AdminAccess} confirms with the Firebase SERVER that this user's role
 * is "admin" (the role saved on the phone is not trusted). Then it loads real data from
 * Firebase and shows:
 *  - occupancy % with a slot-status pie chart
 *  - 8 statistic cards (customers, locations, slots, available, occupied, reserved, bookings,
 *    today's revenue)
 *  - confirmed bookings per day for the last 7 days (bar chart)
 *  - recent bookings and recent activity
 * Pull down or tap ⟳ to refresh. The drawer opens Parking, Slots, Bookings, Users, Reports,
 * Profile and the tools (scan ticket, sample data, log out).
 */
public class AdminMainActivity extends BaseAdminActivity {

    private ActivityAdminMainBinding binding;
    private NavHeaderAdminBinding navHeader;
    private AdminDashboardRepository repository;
    private AdminBookingAdapter bookingAdapter;
    private AdminActivityAdapter activityAdapter;
    private boolean loading;
    private boolean loadedOnce;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (!new AuthRepository(this).isLoggedIn()) {
            AppNavigator.openLogin(this, null);
            return;
        }
        binding = ActivityAdminMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        repository = new AdminDashboardRepository(this);

        applyStatusBarPadding(binding.header.getRoot());
        applyStatusBarScrim(binding.statusBarScrim.getRoot());
        applyNavigationBarPadding(binding.content);
        setupToolbar();
        setupDrawer();
        setupLists();
        setupCharts();

        binding.swipeRefresh.setColorSchemeResources(R.color.brand_secondary);
        binding.swipeRefresh.setOnRefreshListener(this::load);
        binding.btnAllBookings.setOnClickListener(v -> open(AdminBookingsActivity.class));

        // Back closes the drawer first
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                if (binding.drawer.isDrawerOpen(GravityCompat.START)) {
                    binding.drawer.closeDrawer(GravityCompat.START);
                } else {
                    finish();
                }
            }
        });
    }

    /** The server confirmed the admin role → show who is logged in and load the statistics. */
    @Override
    protected void onAdminVerified(@NonNull User admin) {
        binding.header.tvHeaderTitle.setText(getString(R.string.dash_greeting, admin.getFirstName()));
        navHeader.tvName.setText(admin.getFullName());
        navHeader.tvEmail.setText(admin.getEmail());
        ImageUtils.showAvatar(navHeader.imgPhoto, navHeader.tvInitials, admin);
        load();
    }

    /** Not an admin on the server (e.g. role changed) → open the right home screen instead. */
    @Override
    protected void onAccessDenied(@NonNull String message) {
        new AuthRepository(this).loadCurrentUserProfile(new DataCallback<User>() {
            @Override
            public void onSuccess(User user) {
                AppNavigator.openHome(AdminMainActivity.this, user);   // customer → customer home
            }

            @Override
            public void onError(@NonNull String error) {
                AppNavigator.openLogin(AdminMainActivity.this, error);  // blocked / logged out
            }
        });
    }

    @Override
    protected void onRestart() {
        super.onRestart();
        if (isAdminVerified()) load();     // fresh numbers when coming back from other screens
    }

    // ================================================================== setup

    private void setupToolbar() {
        binding.header.toolbar.setTitle(R.string.app_name);
        binding.header.toolbar.setNavigationIcon(R.drawable.ic_menu);
        binding.header.toolbar.setNavigationContentDescription(R.string.nav_open);
        binding.header.toolbar.setNavigationOnClickListener(v -> binding.drawer.openDrawer(GravityCompat.START));
        binding.header.toolbar.inflateMenu(R.menu.menu_admin_dashboard);
        binding.header.toolbar.setOnMenuItemClickListener(item -> {
            if (item.getItemId() == R.id.action_refresh) {
                binding.swipeRefresh.setRefreshing(true);
                load();
                return true;
            }
            if (item.getItemId() == R.id.action_scan) {
                open(com.parkease.app.ui.admin.scan.GateActivity.class);   // Step 17: parked vehicles + scan
                return true;
            }
            return false;
        });
        binding.header.tvHeaderTitle.setText(R.string.nav_admin_dashboard);
        binding.header.tvHeaderSubtitle.setText(getString(R.string.dash_subtitle,
                FormatUtils.day(System.currentTimeMillis())));
    }

    private void setupDrawer() {
        navHeader = NavHeaderAdminBinding.bind(binding.navView.getHeaderView(0));
        binding.navView.setCheckedItem(R.id.nav_admin_dashboard);
        binding.navView.setNavigationItemSelectedListener(this::onDrawerItem);
    }

    private boolean onDrawerItem(@NonNull MenuItem item) {
        binding.drawer.closeDrawer(GravityCompat.START);
        int id = item.getItemId();
        if (id == R.id.nav_admin_parking) open(AdminLocationsActivity.class);
        else if (id == R.id.nav_admin_slots) pickLocationForSlots();
        else if (id == R.id.nav_admin_bookings) open(AdminBookingsActivity.class);
        else if (id == R.id.nav_admin_users) open(AdminUsersActivity.class);
        else if (id == R.id.nav_admin_reports) showReportsInfo();
        else if (id == R.id.nav_admin_profile) open(ProfileActivity.class);
        else if (id == R.id.nav_admin_scan) open(ScanTicketActivity.class);
        else if (id == R.id.nav_admin_gate) open(com.parkease.app.ui.admin.scan.GateActivity.class);
        else if (id == R.id.nav_admin_pricing) open(AdminPricingActivity.class);
        else if (id == R.id.nav_admin_seed) confirmSeed();
        else if (id == R.id.nav_admin_logout) LogoutHelper.confirmAndLogout(this);
        // Dashboard stays selected – the other screens open on top of it
        binding.navView.setCheckedItem(R.id.nav_admin_dashboard);
        return false;
    }

    private void setupLists() {
        bookingAdapter = new AdminBookingAdapter(b -> startActivity(AdminBookingDetailActivity.intent(this, b.getId())));
        binding.rvRecentBookings.setAdapter(bookingAdapter);
        binding.rvRecentBookings.addItemDecoration(new SpaceItemDecoration(
                getResources().getDimensionPixelSize(R.dimen.card_gap), false));
        activityAdapter = new AdminActivityAdapter(this::onActivityClick);
        binding.rvActivity.setAdapter(activityAdapter);
    }

    private void setupCharts() {
        int textColor = color(R.color.text_secondary);

        binding.pieSlots.getDescription().setEnabled(false);
        binding.pieSlots.getLegend().setEnabled(false);
        binding.pieSlots.setDrawEntryLabels(false);
        binding.pieSlots.setHoleRadius(62f);
        binding.pieSlots.setTransparentCircleRadius(0f);
        binding.pieSlots.setHoleColor(Color.TRANSPARENT);
        binding.pieSlots.setCenterTextColor(color(R.color.text_primary));
        binding.pieSlots.setCenterTextSize(12f);
        binding.pieSlots.setRotationEnabled(false);
        binding.pieSlots.setTouchEnabled(false);
        binding.pieSlots.setNoDataText("");

        binding.barBookings.getDescription().setEnabled(false);
        binding.barBookings.getLegend().setEnabled(false);
        binding.barBookings.getAxisRight().setEnabled(false);
        binding.barBookings.getAxisLeft().setAxisMinimum(0f);
        binding.barBookings.getAxisLeft().setGranularity(1f);
        binding.barBookings.getAxisLeft().setTextColor(textColor);
        binding.barBookings.getAxisLeft().setGridColor(color(R.color.stroke));
        binding.barBookings.getXAxis().setPosition(XAxis.XAxisPosition.BOTTOM);
        binding.barBookings.getXAxis().setDrawGridLines(false);
        binding.barBookings.getXAxis().setGranularity(1f);
        binding.barBookings.getXAxis().setTextColor(textColor);
        binding.barBookings.setScaleEnabled(false);
        binding.barBookings.setDoubleTapToZoomEnabled(false);
        binding.barBookings.setNoDataText("");
    }

    // ================================================================== load & show

    private void load() {
        if (loading) return;
        loading = true;
        if (!loadedOnce) {
            binding.stateView.setVisibility(View.VISIBLE);
            binding.stateView.showLoading();
        }
        repository.load(new DataCallback<DashboardStats>() {
            @Override
            public void onSuccess(DashboardStats stats) {
                loading = false;
                boolean refresh = loadedOnce;
                loadedOnce = true;
                binding.swipeRefresh.setRefreshing(false);
                render(stats);
                if (refresh) Snackbar.make(binding.getRoot(), R.string.dash_refreshed, Snackbar.LENGTH_SHORT).show();
            }

            @Override
            public void onError(@NonNull String message) {
                loading = false;
                binding.swipeRefresh.setRefreshing(false);
                if (loadedOnce) {
                    Snackbar.make(binding.getRoot(), message, Snackbar.LENGTH_LONG)
                            .setAction(R.string.action_retry, v -> load()).show();
                } else {
                    binding.stateView.showError(message, v -> load());
                }
            }
        });
    }

    private void render(@NonNull DashboardStats s) {
        // Nothing set up yet → friendly empty state with the next step
        if (s.locations == 0 && s.totalBookings == 0) {
            binding.stateView.setVisibility(View.VISIBLE);
            binding.stateView.showEmpty(R.drawable.ic_location, getString(R.string.dash_empty_title),
                    getString(R.string.dash_empty_msg), getString(R.string.dash_add_location),
                    v -> startActivity(AdminLocationEditActivity.addIntent(this)));
        } else {
            binding.stateView.hide();
        }

        binding.tvUpdated.setText(getString(R.string.dash_updated, FormatUtils.time(System.currentTimeMillis())));

        // Occupancy
        int usable = s.totalSlots - s.maintenanceSlots;
        binding.tvOccupancy.setText(getString(R.string.dash_percent, s.occupancyPercent));
        binding.progressOccupancy.setProgressCompat(s.occupancyPercent, true);
        binding.tvOccupancyDetail.setText(getString(R.string.dash_occupancy_detail,
                s.occupiedSlots + s.reservedSlots, usable, s.maintenanceSlots));
        renderPie(s);

        // Cards
        stat(binding.cardCustomers, String.valueOf(s.customers), getString(R.string.dash_customers_sub, s.disabledCustomers));
        stat(binding.cardLocations, String.valueOf(s.locations), getString(R.string.dash_locations_sub, s.activeLocations));
        stat(binding.cardSlots, String.valueOf(s.totalSlots), getString(R.string.dash_total_slots_sub, s.maintenanceSlots));
        stat(binding.cardAvailable, String.valueOf(s.availableSlots), getString(R.string.dash_available_sub));
        stat(binding.cardOccupied, String.valueOf(s.occupiedSlots), getString(R.string.dash_occupied_sub));
        stat(binding.cardReserved, String.valueOf(s.reservedSlots), getString(R.string.dash_reserved_sub));
        stat(binding.cardBookings, String.valueOf(s.totalBookings), getString(R.string.dash_bookings_sub, s.todayBookings));
        stat(binding.cardRevenue, FormatUtils.money(s.todayRevenue), getString(R.string.dash_revenue_sub));
        binding.cardCustomers.setOnClickListener(v -> open(AdminUsersActivity.class));
        binding.cardLocations.setOnClickListener(v -> open(AdminLocationsActivity.class));
        binding.cardSlots.setOnClickListener(v -> pickLocationForSlots());
        binding.cardBookings.setOnClickListener(v -> open(AdminBookingsActivity.class));

        renderBar(s);

        // Lists
        bookingAdapter.submitList(s.recentBookings);
        binding.tvNoBookings.setVisibility(s.recentBookings.isEmpty() ? View.VISIBLE : View.GONE);
        binding.btnAllBookings.setVisibility(s.recentBookings.isEmpty() ? View.GONE : View.VISIBLE);
        activityAdapter.submitList(s.activities);
        binding.tvNoActivity.setVisibility(s.activities.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void renderPie(@NonNull DashboardStats s) {
        List<PieEntry> entries = new ArrayList<>();
        List<Integer> colors = new ArrayList<>();
        addSlice(entries, colors, s.availableSlots, R.color.slot_available);
        addSlice(entries, colors, s.reservedSlots, R.color.slot_reserved);
        addSlice(entries, colors, s.occupiedSlots, R.color.slot_occupied);
        addSlice(entries, colors, s.maintenanceSlots, R.color.slot_maintenance);
        if (entries.isEmpty()) {
            binding.pieSlots.clear();
            return;
        }
        PieDataSet set = new PieDataSet(entries, "");
        set.setColors(colors);
        set.setDrawValues(false);
        set.setSliceSpace(2f);
        binding.pieSlots.setData(new PieData(set));
        binding.pieSlots.setCenterText(s.totalSlots + "\n" + getString(R.string.as_total));
        binding.pieSlots.animateY(600);
        binding.pieSlots.invalidate();
    }

    private void addSlice(@NonNull List<PieEntry> entries, @NonNull List<Integer> colors, int value, @ColorRes int color) {
        if (value <= 0) return;
        entries.add(new PieEntry(value));
        colors.add(color(color));
    }

    private void renderBar(@NonNull DashboardStats s) {
        List<BarEntry> entries = new ArrayList<>();
        String[] labels = new String[DashboardStats.CHART_DAYS];
        LocalDate today = LocalDate.now();
        int total = 0;
        for (int i = 0; i < DashboardStats.CHART_DAYS; i++) {
            entries.add(new BarEntry(i, s.bookingsPerDay[i]));
            total += s.bookingsPerDay[i];
            LocalDate d = today.minusDays(DashboardStats.CHART_DAYS - 1 - i);
            labels[i] = d.getDayOfWeek().getDisplayName(TextStyle.SHORT, Locale.ENGLISH);
        }
        binding.tvChartEmpty.setVisibility(total == 0 ? View.VISIBLE : View.GONE);
        BarDataSet set = new BarDataSet(entries, "");
        set.setColor(color(R.color.brand_secondary));
        set.setValueTextColor(color(R.color.text_primary));
        set.setValueTextSize(11f);
        set.setValueFormatter(new ValueFormatter() {
            @Override
            public String getFormattedValue(float value) {
                return value > 0 ? String.valueOf((int) value) : "";
            }
        });
        BarData data = new BarData(set);
        data.setBarWidth(0.55f);
        binding.barBookings.getXAxis().setValueFormatter(new IndexAxisValueFormatter(labels));
        binding.barBookings.setData(data);
        binding.barBookings.animateY(600);
        binding.barBookings.invalidate();
    }

    private static void stat(@NonNull com.parkease.app.ui.components.DashboardCardView card,
                             @NonNull String value, @NonNull String subtitle) {
        card.setValue(value);
        card.setSubtitle(subtitle);
    }

    // ================================================================== navigation

    private void onActivityClick(@NonNull AdminActivity a) {
        if (a.bookingId != null) startActivity(AdminBookingDetailActivity.intent(this, a.bookingId));
        else if (a.userId != null) startActivity(AdminUserDetailActivity.intent(this, a.userId));
    }

    private void open(@NonNull Class<?> screen) {
        startActivity(new Intent(this, screen));
    }

    /** Slots belong to a location → pick one, then open its slot manager. */
    private void pickLocationForSlots() {
        final Subscription[] sub = {Subscription.EMPTY};
        sub[0] = new AdminLocationRepository(this).observeAll(new DataCallback<List<ParkingLocation>>() {
            @Override
            public void onSuccess(List<ParkingLocation> locations) {
                sub[0].cancel();
                if (isFinishing()) return;
                if (locations.isEmpty()) {
                    Snackbar.make(binding.getRoot(), R.string.dash_no_locations, Snackbar.LENGTH_LONG)
                            .setAction(R.string.dash_add_location,
                                    v -> startActivity(AdminLocationEditActivity.addIntent(AdminMainActivity.this)))
                            .show();
                    return;
                }
                String[] names = new String[locations.size()];
                for (int i = 0; i < names.length; i++) {
                    ParkingLocation l = locations.get(i);
                    names[i] = getString(R.string.dash_pick_location_item, l.getName(), l.getTotalSlots());
                }
                new MaterialAlertDialogBuilder(AdminMainActivity.this)
                        .setTitle(R.string.dash_pick_location)
                        .setItems(names, (d, which) -> startActivity(
                                AdminSlotsActivity.intent(AdminMainActivity.this, locations.get(which).getId())))
                        .show();
            }

            @Override
            public void onError(@NonNull String message) {
                sub[0].cancel();
                Snackbar.make(binding.getRoot(), message, Snackbar.LENGTH_LONG).show();
            }
        });
    }

    private void showReportsInfo() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.dash_reports_title)
                .setMessage(R.string.dash_reports_msg)
                .setPositiveButton(R.string.action_ok, null)
                .show();
    }

    // ================================================================== sample data (Step 7)

    private void confirmSeed() {
        new MaterialAlertDialogBuilder(this)
                .setTitle(R.string.admin_seed_title)
                .setMessage(R.string.admin_seed_message)
                .setNegativeButton(R.string.action_cancel, null)
                .setPositiveButton(R.string.admin_seed_confirm, (d, w) -> seed())
                .show();
    }

    private void seed() {
        binding.stateView.setVisibility(View.VISIBLE);
        binding.stateView.showLoading();
        new SampleDataSeeder(this).seed(new DataCallback<Void>() {
            @Override
            public void onSuccess(Void data) {
                new MaterialAlertDialogBuilder(AdminMainActivity.this)
                        .setMessage(R.string.admin_seed_done)
                        .setPositiveButton(R.string.action_ok, null)
                        .show();
                loadedOnce = false;
                load();
            }

            @Override
            public void onError(@NonNull String message) {
                binding.stateView.hide();
                showMessage(message);
            }
        });
    }

    private int color(@ColorRes int res) {
        return ContextCompat.getColor(this, res);
    }
}
