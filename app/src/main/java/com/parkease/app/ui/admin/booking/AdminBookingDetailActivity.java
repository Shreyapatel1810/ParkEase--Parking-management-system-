package com.parkease.app.ui.admin.booking;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;

import androidx.annotation.DrawableRes;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.StringRes;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.parkease.app.R;
import com.parkease.app.adapters.BookingAdapter;
import com.parkease.app.databinding.ActivityAdminBookingDetailBinding;
import com.parkease.app.databinding.DialogAdminCancelBinding;
import com.parkease.app.databinding.ItemProfileRowBinding;
import com.parkease.app.models.Booking;
import com.parkease.app.models.CancellationPolicy;
import com.parkease.app.models.Payment;
import com.parkease.app.repository.AdminBookingRepository;
import com.parkease.app.repository.BookingRepository;
import com.parkease.app.repository.DataCallback;
import com.parkease.app.repository.PaymentRepository;
import com.parkease.app.repository.Subscription;
import com.parkease.app.ui.admin.BaseAdminActivity;
import com.parkease.app.ui.admin.scan.VerifyTicketActivity;
import com.parkease.app.ui.admin.user.AdminUserDetailActivity;
import com.parkease.app.utils.Constants;
import com.parkease.app.utils.FormatUtils;
import com.parkease.app.utils.VehicleNumberUtils;

/**
 * STEP 16 – One booking as the admin sees it: customer, vehicle, slot, time, amount, payment,
 * entry/exit and cancellation details. Actions:
 *  - View customer
 *  - Open gate check (record entry / exit, Step 13)
 *  - Cancel booking (authorised: reason + refund choice, customer is notified)
 */
public class AdminBookingDetailActivity extends BaseAdminActivity {

    public static Intent intent(@NonNull Context c, @NonNull String bookingId) {
        return new Intent(c, AdminBookingDetailActivity.class).putExtra(Constants.EXTRA_BOOKING_ID, bookingId);
    }

    private ActivityAdminBookingDetailBinding binding;
    private AdminBookingRepository repository;
    private PaymentRepository paymentRepository;
    private Subscription bookingSub = Subscription.EMPTY;
    private Subscription paymentSub = Subscription.EMPTY;
    private String bookingId;
    @Nullable private Booking booking;
    @Nullable private Payment payment;
    @Nullable private String observedPaymentId;
    private CancellationPolicy policy = new CancellationPolicy();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        if (denied()) return;
        bookingId = getIntent().getStringExtra(Constants.EXTRA_BOOKING_ID);
        if (bookingId == null) {
            finish();
            return;
        }
        binding = ActivityAdminBookingDetailBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());
        repository = new AdminBookingRepository(this);
        paymentRepository = new PaymentRepository(this);

        setupHeader(binding.header, getString(R.string.abd_title, ""), null, false);
        applyStatusBarScrim(binding.statusBarScrim.getRoot());
        applyNavigationBarPadding(binding.actionBar);
        label(binding.rowCustomer, R.drawable.ic_profile, R.string.abd_customer);
        label(binding.rowVehicle, R.drawable.ic_car, R.string.abd_vehicle);
        label(binding.rowPlace, R.drawable.ic_location, R.string.abd_place);
        label(binding.rowTime, R.drawable.ic_clock, R.string.abd_time);
        label(binding.rowAmount, R.drawable.ic_rupee, R.string.abd_amount);
        label(binding.rowPayment, R.drawable.ic_receipt, R.string.abd_payment);
        label(binding.rowGate, R.drawable.ic_qr_scan, R.string.abd_gate);
        label(binding.rowCancel, R.drawable.ic_close, R.string.abd_cancellation);
        label(binding.rowCreated, R.drawable.ic_bookings, R.string.abd_created);
        binding.stateView.showLoading();

        new BookingRepository(this).loadCancellationPolicy(new DataCallback<CancellationPolicy>() {
            @Override public void onSuccess(CancellationPolicy p) { policy = p; }
            @Override public void onError(@NonNull String message) { }
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (binding == null) return;
        bookingSub = new BookingRepository(this).observeBooking(bookingId, new DataCallback<Booking>() {
            @Override
            public void onSuccess(Booking b) {
                booking = b;
                if (b == null) {
                    binding.stateView.showEmpty(R.drawable.ic_bookings, getString(R.string.summary_not_found),
                            null, null, null);
                    return;
                }
                binding.stateView.hide();
                observePayment(b.getPaymentId());
                render();
            }

            @Override
            public void onError(@NonNull String message) {
                binding.stateView.showError(message, v -> recreate());
            }
        });
    }

    @Override
    protected void onStop() {
        bookingSub.cancel();
        paymentSub.cancel();
        observedPaymentId = null;
        super.onStop();
    }

    private void observePayment(@Nullable String paymentId) {
        if (TextUtils.equals(paymentId, observedPaymentId)) return;
        paymentSub.cancel();
        observedPaymentId = paymentId;
        payment = null;
        if (paymentId == null) return;
        paymentSub = paymentRepository.observePayment(paymentId, new DataCallback<Payment>() {
            @Override
            public void onSuccess(Payment p) {
                payment = p;
                render();
            }

            @Override
            public void onError(@NonNull String message) { }
        });
    }

    // ================================================================== screen

    private void render() {
        Booking b = booking;
        if (b == null) return;
        binding.header.tvHeaderTitle.setText(getString(R.string.abd_title, safe(b.getBookingCode())));
        binding.tvCode.setText(b.getBookingCode());
        binding.tvBookingId.setText("ID " + b.getId());
        BookingAdapter.bindStatus(binding.tvStatus, b);

        value(binding.rowCustomer, TextUtils.isEmpty(b.getUserName()) ? b.getUserId() : b.getUserName());
        binding.rowVehicle.imgIcon.setImageResource(Constants.VEHICLE_BIKE.equals(b.getVehicleType())
                ? R.drawable.ic_bike : R.drawable.ic_car);
        value(binding.rowVehicle, b.getVehicleNumber() == null ? "—"
                : VehicleNumberUtils.format(b.getVehicleNumber()) + " · " + safe(b.getVehicleType()));
        value(binding.rowPlace, safe(b.getLocationName()) + "\n" + getString(R.string.summary_slot_value,
                safe(b.getSlotNumber()), safe(b.getSlotId())));
        value(binding.rowTime, FormatUtils.timeRange(b.getStartTime(), b.getEndTime()));
        value(binding.rowAmount, FormatUtils.money(b.getAmount()));
        if (payment != null) {
            binding.rowPayment.imgIcon.setImageResource(Payment.methodIcon(payment.getMethod()));
            value(binding.rowPayment, getString(R.string.gate_payment_value,
                    getString(Payment.methodLabel(payment.getMethod())),
                    getString(Payment.statusLabel(payment.getStatus())), safe(payment.getTransactionId())));
        } else {
            value(binding.rowPayment, getString(b.isPending() ? R.string.mb_payment_awaiting : R.string.gate_payment_none));
        }
        if (b.getExitTime() > 0) {
            value(binding.rowGate, getString(R.string.gate_entered_exited_value,
                    FormatUtils.dateTime(b.getEntryTime()), FormatUtils.dateTime(b.getExitTime())));
        } else if (b.getEntryTime() > 0) {
            value(binding.rowGate, getString(R.string.gate_entered_value, FormatUtils.dateTime(b.getEntryTime())));
        } else {
            value(binding.rowGate, getString(R.string.gate_not_entered));
        }
        if (b.isCancelled()) {
            binding.rowCancel.getRoot().setVisibility(View.VISIBLE);
            String who = b.getCancelledBy() != null
                    ? getString(R.string.abd_cancelled_by_admin, safe(b.getCancelReason()))
                    : getString(R.string.abd_cancelled_by_customer);
            value(binding.rowCancel, getString(R.string.abd_cancel_value,
                    who + (b.getCancelledAt() > 0 ? " · " + FormatUtils.dateTime(b.getCancelledAt()) : ""),
                    FormatUtils.money(b.getRefundAmount())));
        } else {
            binding.rowCancel.getRoot().setVisibility(View.GONE);
        }
        value(binding.rowCreated, b.getCreatedAt() > 0 ? FormatUtils.dateTime(b.getCreatedAt()) : "—");

        // Actions
        binding.btnCustomer.setOnClickListener(v ->
                startActivity(AdminUserDetailActivity.intent(this, b.getUserId())));
        boolean gate = b.isConfirmed() || b.isActive();
        binding.btnGate.setVisibility(gate ? View.VISIBLE : View.GONE);
        binding.btnGate.setOnClickListener(v ->
                startActivity(VerifyTicketActivity.forCode(this, safe(b.getBookingCode()))));
        boolean canCancel = AdminBookingRepository.canAdminCancel(b);
        binding.btnCancel.setVisibility(canCancel ? View.VISIBLE : View.GONE);
        binding.btnCancel.setOnClickListener(v -> askCancel(b));
    }

    // ================================================================== authorised cancellation

    private void askCancel(@NonNull Booking b) {
        DialogAdminCancelBinding d = DialogAdminCancelBinding.inflate(getLayoutInflater());
        double policyRefund = policy.refundFor(b, System.currentTimeMillis());
        boolean nothingPaid = b.isCashPayment() || b.getPaymentId() == null;
        d.radioFull.setText(getString(R.string.abd_refund_full, FormatUtils.money(b.getAmount())));
        d.radioPolicy.setText(getString(R.string.abd_refund_policy, FormatUtils.money(policyRefund)));
        if (nothingPaid) {                // cash or unpaid hold → no refund to choose
            d.tvRefundTitle.setVisibility(View.GONE);
            d.groupRefund.setVisibility(View.GONE);
            d.tvCashNote.setVisibility(View.VISIBLE);
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(getString(R.string.abd_cancel_title, safe(b.getBookingCode())))
                .setView(d.getRoot())
                .setNegativeButton(R.string.cancel_keep, null)
                .setPositiveButton(R.string.abd_cancel_confirm, null)
                .create();
        dialog.setOnShowListener(x -> dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(v -> {
            String reason = d.etReason.getText() == null ? "" : d.etReason.getText().toString().trim();
            if (reason.length() < 3 || reason.length() > 200) {
                d.tilReason.setError(getString(R.string.abd_err_reason));
                return;
            }
            int checked = d.groupRefund.getCheckedRadioButtonId();
            AdminBookingRepository.Refund choice = checked == R.id.radioPolicy ? AdminBookingRepository.Refund.POLICY
                    : checked == R.id.radioNone ? AdminBookingRepository.Refund.NONE : AdminBookingRepository.Refund.FULL;
            double refund = AdminBookingRepository.refundAmount(b, choice, policyRefund);
            dialog.dismiss();
            cancel(b, reason, refund);
        }));
        dialog.show();
    }

    private void cancel(@NonNull Booking b, @NonNull String reason, double refund) {
        binding.loading.show();
        repository.cancel(b, payment, reason, refund, new DataCallback<Double>() {
            @Override
            public void onSuccess(Double amount) {
                binding.loading.hide();
                showMessage(getString(R.string.abd_cancelled, FormatUtils.money(amount)));
            }

            @Override
            public void onError(@NonNull String message) {
                binding.loading.hide();
                showMessage(message);
            }
        });
    }

    // ================================================================== helpers

    private static void label(@NonNull ItemProfileRowBinding row, @DrawableRes int icon, @StringRes int text) {
        row.imgIcon.setImageResource(icon);
        row.tvLabel.setText(text);
    }

    private static void value(@NonNull ItemProfileRowBinding row, @Nullable String text) {
        row.tvValue.setText(text == null ? "—" : text);
    }

    @NonNull
    private static String safe(@Nullable String s) {
        return s == null ? "—" : s;
    }
}
