package com.tfmhntspn.subguard.fragments;

import android.app.AlertDialog;
import android.content.Intent;
import android.os.Bundle;
import android.view.*;
import android.widget.*;

import androidx.annotation.*;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.google.firebase.auth.*;
import com.tfmhntspn.subguard.R;
import com.tfmhntspn.subguard.databinding.FragmentSplitsBinding;
import com.tfmhntspn.subguard.repositories.*;

import java.util.*;

public class SplitsFragment extends Fragment {

    private FragmentSplitsBinding binding;

    private final SharedBillRepository bills =
            new SharedBillRepository();

    private final PublicProfileRepository profiles =
            new PublicProfileRepository();

    private final UserRepository users =
            new UserRepository();

    private String myUid;
    private SharedBillRepository.ListenerHandle billsHandle;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {

        binding = FragmentSplitsBinding.inflate(
                inflater, container, false);

        return binding.getRoot();
    }

    @Override
    public void onViewCreated(
            @NonNull View view,
            @Nullable Bundle savedInstanceState) {

        super.onViewCreated(view, savedInstanceState);

        FirebaseUser user =
                FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) return;

        myUid = user.getUid();

        users.ensurePublicId(user, null);

        binding.btnAddRoommate.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(
                        R.id.action_splitsFragment_to_addRoommateFragment));

        binding.btnShareSubscription.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(
                        R.id.action_splitsFragment_to_shareSubscriptionFragment));

        binding.btnHouseholdSettings.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(
                        R.id.action_splitsFragment_to_householdSettingsFragment));
    }

    private void startObservingBills() {
        stopObservingBills();

        if (binding == null || myUid == null) return;

        binding.tvNoSharedBills.setText(
                "Loading shared subscriptions...");

        billsHandle = bills.observeMyBills(new SharedBillRepository.ListCallback() {

            @Override
            public void loaded(List<SharedBillRepository.Bill> records) {

                if (binding == null) return;

                binding.layoutSharedBills.removeAllViews();

                binding.tvNoSharedBills.setVisibility(
                        records.isEmpty() ? View.VISIBLE : View.GONE);

                binding.tvNoSharedBills.setText(
                        "No shared subscriptions yet");

                for (SharedBillRepository.Bill bill : records) {
                    addBill(bill);
                }
            }

            @Override
            public void failed(String error) {

                if (binding != null) {
                    binding.tvNoSharedBills.setVisibility(View.VISIBLE);
                    binding.tvNoSharedBills.setText(
                            "Unable to load bills: " + error);
                }
            }
        });
    }

    private void stopObservingBills() {
        if (billsHandle != null) {
            billsHandle.remove();
            billsHandle = null;
        }
    }

    private void addBill(SharedBillRepository.Bill bill) {

        LinearLayout card = new LinearLayout(requireContext());

        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card_rounded);
        card.setPadding(dp(16), dp(14), dp(16), dp(14));

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);

        params.bottomMargin = dp(12);
        card.setLayoutParams(params);

        String name = (bill.subscriptionName == null || bill.subscriptionName.trim().isEmpty())
                ? "Shared subscription"
                : bill.subscriptionName.trim();

        String cycle = (bill.billingCycle == null || bill.billingCycle.trim().isEmpty())
                ? "Monthly"
                : bill.billingCycle.trim();

        boolean allApproved = bill.allApproved();
        boolean hasDeclined = bill.approvals.containsValue("declined");
        boolean hasPayments = !bill.paidReports.isEmpty() || !bill.confirmed.isEmpty();

        // Top header: title + summary on left, owner options menu on right
        LinearLayout header = new LinearLayout(requireContext());
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.TOP);
        card.addView(header);

        LinearLayout details = new LinearLayout(requireContext());
        details.setOrientation(LinearLayout.VERTICAL);
        details.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        header.addView(details);

        addLine(details, name, true, R.color.text_primary);

        int peopleCount = bill.shares.size();
        String meta = money(bill.amountCents, bill.currency)
                + " · " + cycle
                + " · " + peopleCount + (peopleCount == 1 ? " person" : " people");
        addLine(details, meta, false, R.color.text_secondary);

        // Status pill badge
        if (allApproved) {
            addBadge(details, "Active · All approved",
                    R.drawable.bg_pill_green, R.color.accent_green_text);
        } else if (hasDeclined) {
            addBadge(details, "Declined by a participant",
                    R.drawable.bg_pill_red, R.color.danger_red);
        } else {
            int approvedCount = 0;
            for (String status : bill.approvals.values()) {
                if ("approved".equals(status)) approvedCount++;
            }
            addBadge(details,
                    "Waiting for approval (" + approvedCount + "/" + bill.approvals.size() + ")",
                    R.drawable.bg_pill_amber, R.color.warning_amber);
        }

        if (myUid.equals(bill.ownerId)) {
            TextView menu = new TextView(requireContext());
            menu.setText("☰");
            menu.setTextSize(18);
            menu.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_primary));
            menu.setContentDescription("Shared subscription options");
            menu.setGravity(Gravity.CENTER);
            menu.setPadding(dp(12), dp(6), dp(12), dp(6));
            menu.setBackgroundResource(R.drawable.bg_pill_elevated);
            LinearLayout.LayoutParams menuParams = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT);
            menuParams.setMarginStart(dp(8));
            menu.setLayoutParams(menuParams);
            header.addView(menu);

            List<String> optionLabels = new ArrayList<>();
            List<Runnable> optionActions = new ArrayList<>();

            if (!hasPayments) {
                optionLabels.add("Edit split");
                optionActions.add(() -> openEditSplit(bill));
            }
            if (allApproved && hasPayments) {
                optionLabels.add("Start new billing cycle");
                optionActions.add(() -> confirmNewCycle(bill, name));
            }
            optionLabels.add(allApproved ? "Delete split" : "Cancel split");
            optionActions.add(() -> confirmDeleteSplit(bill, name));

            menu.setOnClickListener(v -> new AlertDialog.Builder(requireContext())
                    .setTitle(name)
                    .setItems(optionLabels.toArray(new String[0]),
                            (dialog, which) -> optionActions.get(which).run())
                    .show());
        }

        // Your share + payer summary
        Long myShare = bill.shares.get(myUid);
        if (myShare != null) {
            String sharePrefix = "Your share: " + money(myShare, bill.currency);
            if (myUid.equals(bill.payerId)) {
                addLine(card, sharePrefix + " · You are the payer", false, R.color.text_primary);
            } else {
                TextView shareLine = addLine(
                        card,
                        sharePrefix + " · Paid by ...",
                        false,
                        R.color.text_primary);
                if (bill.payerId != null && !bill.payerId.isEmpty()) {
                    profiles.load(bill.payerId, (uid, payerName, id) -> {
                        if (binding != null) {
                            shareLine.setText(sharePrefix + " · Paid by " + payerName);
                        }
                    });
                }
            }
        }

        addDivider(card);

        if (!allApproved) {
            // Show per-participant approval breakdown
            for (Map.Entry<String, Long> share : bill.shares.entrySet()) {
                String memberUid = share.getKey();
                String status = bill.approvals.get(memberUid);
                String statusLabel = "approved".equals(status)
                        ? "Approved"
                        : "declined".equals(status)
                          ? "Declined"
                          : "Pending";
                int statusColor = "approved".equals(status)
                        ? R.color.accent_green_text
                        : "declined".equals(status)
                          ? R.color.danger_red
                          : R.color.warning_amber;

                LinearLayout row = createParticipantRow(card);
                String initialName = memberUid.equals(myUid) ? "You" : "Participant";
                TextView labelView = addRowLabel(
                        row,
                        initialName + " · " + money(share.getValue(), bill.currency));
                addRowStatus(row, statusLabel, statusColor);

                if (!memberUid.equals(myUid)) {
                    profiles.load(memberUid, (uid, userName, id) -> {
                        if (binding != null) {
                            labelView.setText(
                                    userName + " · " + money(share.getValue(), bill.currency));
                        }
                    });
                }
            }

            if ("pending".equals(bill.approvals.get(myUid))) {
                LinearLayout actions = createActionRow(card);
                action(actions, "Approve", () -> decide(bill.id, "approved"), true);
                action(actions, "Decline", () -> decide(bill.id, "declined"), false);
            }

        } else {

            if (!myUid.equals(bill.payerId)) {

                boolean confirmed = "yes".equals(bill.confirmed.get(myUid));
                boolean reported = "yes".equals(bill.paidReports.get(myUid));

                String paymentText = confirmed
                        ? "Payment confirmed"
                        : reported
                          ? "Marked sent · awaiting payer confirmation"
                          : "Payment not reported yet";
                int paymentColor = confirmed
                        ? R.color.accent_green_text
                        : reported
                          ? R.color.warning_amber
                          : R.color.text_secondary;

                addLine(card, paymentText, false, paymentColor);

                if (!reported) {
                    LinearLayout actions = createActionRow(card);
                    action(actions, "I sent payment",
                            () -> updatePaid(bill.id, null), false);
                }

            } else {

                for (Map.Entry<String, Long> share : bill.shares.entrySet()) {

                    String other = share.getKey();
                    if (other.equals(myUid)) continue;

                    boolean confirmed = "yes".equals(bill.confirmed.get(other));
                    boolean reported = "yes".equals(bill.paidReports.get(other));

                    String statusLabel = confirmed
                            ? "Paid"
                            : reported
                              ? "Sent · confirm"
                              : "Outstanding";
                    int statusColor = confirmed
                            ? R.color.accent_green_text
                            : reported
                              ? R.color.warning_amber
                              : R.color.text_secondary;

                    LinearLayout row = createParticipantRow(card);
                    TextView labelView = addRowLabel(
                            row,
                            "Participant · " + money(share.getValue(), bill.currency));
                    addRowStatus(row, statusLabel, statusColor);

                    profiles.load(other, (uid, userName, id) -> {
                        if (binding != null) {
                            labelView.setText(
                                    userName + " · " + money(share.getValue(), bill.currency));
                        }
                    });

                    boolean canConfirm = reported && !confirmed;
                    boolean canRemind = !confirmed;

                    if (canConfirm || canRemind) {
                        LinearLayout actions = createActionRow(card);
                        if (canConfirm) {
                            action(actions, "Confirm paid",
                                    () -> updatePaid(bill.id, other), canRemind);
                        }
                        if (canRemind) {
                            action(actions, "Share reminder",
                                    () -> sendReminder(bill, other, share.getValue()), false);
                        }
                    }
                }

                if (allOtherParticipantsPaid(bill)) {
                    addLine(card, "All participants paid for this cycle",
                            false, R.color.accent_green_text);
                    LinearLayout actions = createActionRow(card);
                    action(actions, "Start new billing cycle",
                            () -> confirmNewCycle(bill, name), false);
                }
            }
        }

        binding.layoutSharedBills.addView(card);
    }

    private boolean allOtherParticipantsPaid(SharedBillRepository.Bill bill) {
        boolean hasOther = false;
        for (String uid : bill.shares.keySet()) {
            if (uid.equals(bill.payerId)) continue;
            hasOther = true;
            if (!"yes".equals(bill.confirmed.get(uid))) {
                return false;
            }
        }
        return hasOther;
    }

    private void confirmNewCycle(SharedBillRepository.Bill bill, String name) {
        new AlertDialog.Builder(requireContext())
                .setTitle("Start new billing cycle?")
                .setMessage("Reset payment statuses for " + name
                        + " so participants can pay for the next cycle? Your split and approvals stay intact.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Start new cycle",
                        (dialog, which) -> bills.resetPayments(bill.id, new SharedBillRepository.Callback() {
                            @Override
                            public void success() {
                                if (isAdded()) {
                                    Toast.makeText(
                                            requireContext(),
                                            "Started new billing cycle",
                                            Toast.LENGTH_SHORT
                                    ).show();
                                }
                            }

                            @Override
                            public void failure(String message) {
                                if (isAdded()) {
                                    Toast.makeText(
                                            requireContext(),
                                            "Unable to reset cycle: " + message,
                                            Toast.LENGTH_LONG
                                    ).show();
                                }
                            }
                        }))
                .show();
    }

    private void openEditSplit(SharedBillRepository.Bill bill) {
        Bundle args = new Bundle();
        args.putString("edit_bill_id", bill.id);
        NavHostFragment.findNavController(this).navigate(
                R.id.action_splitsFragment_to_shareSubscriptionFragment, args);
    }

    private void confirmDeleteSplit(SharedBillRepository.Bill bill, String name) {
        boolean active = bill.allApproved();
        new AlertDialog.Builder(requireContext())
                .setTitle(active ? "Delete " + name + "?" : "Cancel " + name + "?")
                .setMessage(active
                        ? "This will permanently delete this shared split for all participants."
                        : "This will cancel this shared split and remove pending invitations for all participants.")
                .setNegativeButton("Back", null)
                .setPositiveButton(active ? "Delete" : "Cancel split",
                        (dialog, which) -> bills.delete(bill.id, new SharedBillRepository.Callback() {
                            @Override
                            public void success() {
                                if (isAdded()) {
                                    Toast.makeText(
                                            requireContext(),
                                            active ? "Shared split deleted" : "Shared split cancelled",
                                            Toast.LENGTH_SHORT
                                    ).show();
                                }
                            }

                            @Override
                            public void failure(String message) {
                                if (isAdded()) {
                                    Toast.makeText(
                                            requireContext(),
                                            "Unable to delete split: " + message,
                                            Toast.LENGTH_LONG
                                    ).show();
                                }
                            }
                        }))
                .show();
    }

    private void decide(String id, String choice) {

        new AlertDialog.Builder(requireContext())
                .setMessage(
                        choice.equals("approved")
                                ? "Approve this split?"
                                : "Decline this split?")
                .setNegativeButton("Back", null)
                .setPositiveButton("Confirm",
                        (dialog, which) ->
                                bills.decide(id, choice, callback()))
                .show();
    }

    private void updatePaid(String id, String other) {

        if (other == null) {
            bills.reportPaid(id, callback());
        } else {
            bills.confirmPaid(id, other, callback());
        }
    }

    private SharedBillRepository.Callback callback() {

        return new SharedBillRepository.Callback() {

            @Override
            public void success() {
                // Live listener automatically updates the UI.
            }

            @Override
            public void failure(String message) {

                if (isAdded()) {
                    Toast.makeText(
                            requireContext(),
                            message,
                            Toast.LENGTH_LONG
                    ).show();
                }
            }
        };
    }

    private void sendReminder(
            SharedBillRepository.Bill bill,
            String uid,
            long amount) {

        profiles.load(uid, (id, name, publicId) -> {

            if (!isAdded()) return;

            String message =
                    "Hi " + name
                            + ", a friendly reminder that your share of "
                            + bill.subscriptionName
                            + " is " + money(amount, bill.currency)
                            + ". Please send it when you can. Thanks!";

            Intent intent = new Intent(Intent.ACTION_SEND);

            intent.setType("text/plain");
            intent.putExtra(Intent.EXTRA_TEXT, message);

            startActivity(Intent.createChooser(
                    intent,
                    "Share payment reminder"));
        });
    }

    private TextView addLine(
            LinearLayout parent,
            String content,
            boolean heading,
            int colorRes) {

        TextView text = new TextView(requireContext());

        text.setText(content);
        text.setTextSize(heading ? 16 : 13);

        text.setTextColor(ContextCompat.getColor(
                requireContext(),
                colorRes));

        if (heading) {
            text.setTypeface(null, android.graphics.Typeface.BOLD);
        }

        text.setPadding(0, dp(3), 0, dp(3));
        parent.addView(text);

        return text;
    }

    private void addBadge(
            LinearLayout parent,
            String content,
            int bgRes,
            int textColorRes) {

        TextView badge = new TextView(requireContext());
        badge.setText(content);
        badge.setTextSize(11);
        badge.setTypeface(null, android.graphics.Typeface.BOLD);
        badge.setBackgroundResource(bgRes);
        badge.setTextColor(ContextCompat.getColor(requireContext(), textColorRes));
        badge.setPadding(dp(10), dp(4), dp(10), dp(4));

        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(6);
        params.bottomMargin = dp(4);
        badge.setLayoutParams(params);

        parent.addView(badge);
    }

    private void addDivider(LinearLayout parent) {
        View divider = new View(requireContext());
        divider.setBackgroundColor(
                ContextCompat.getColor(requireContext(), R.color.card_border));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(1));
        params.topMargin = dp(8);
        params.bottomMargin = dp(8);
        divider.setLayoutParams(params);
        parent.addView(divider);
    }

    private LinearLayout createParticipantRow(LinearLayout parent) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(4);
        row.setLayoutParams(params);
        parent.addView(row);
        return row;
    }

    private TextView addRowLabel(LinearLayout row, String content) {
        TextView text = new TextView(requireContext());
        text.setText(content);
        text.setTextSize(13);
        text.setTextColor(ContextCompat.getColor(requireContext(), R.color.text_primary));
        text.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        row.addView(text);
        return text;
    }

    private void addRowStatus(LinearLayout row, String status, int colorRes) {
        TextView text = new TextView(requireContext());
        text.setText(status);
        text.setTextSize(12);
        text.setTypeface(null, android.graphics.Typeface.BOLD);
        text.setTextColor(ContextCompat.getColor(requireContext(), colorRes));
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.setMarginStart(dp(8));
        text.setLayoutParams(params);
        row.addView(text);
    }

    private LinearLayout createActionRow(LinearLayout parent) {
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(6);
        params.bottomMargin = dp(4);
        row.setLayoutParams(params);
        parent.addView(row);
        return row;
    }

    private void action(
            LinearLayout parent,
            String label,
            Runnable click,
            boolean addEndMargin) {

        TextView button = new TextView(requireContext());

        String lower = label.toLowerCase(Locale.ROOT);
        boolean destructive = lower.contains("decline");
        boolean primary = lower.contains("approve") || lower.contains("confirm");

        button.setText(label);
        button.setTextSize(12);
        button.setTypeface(
                null,
                android.graphics.Typeface.BOLD);

        button.setGravity(Gravity.CENTER);
        button.setMinHeight(dp(36));
        button.setPadding(dp(12), dp(8), dp(12), dp(8));

        button.setBackgroundResource(
                destructive
                        ? R.drawable.bg_pill_red
                        : primary
                          ? R.drawable.bg_pill_green
                          : R.drawable.bg_pill_elevated);

        button.setTextColor(ContextCompat.getColor(
                requireContext(),
                destructive
                        ? R.color.danger_red
                        : primary
                          ? R.color.accent_green_text
                          : R.color.text_primary));

        button.setClickable(true);
        button.setFocusable(true);

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.WRAP_CONTENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);

        if (addEndMargin) {
            params.setMarginEnd(dp(8));
        }

        button.setLayoutParams(params);

        parent.addView(button);

        button.setOnClickListener(v -> click.run());
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private String money(long cents, String currency) {
        String code = (currency == null || currency.trim().isEmpty())
                ? "CAD"
                : currency.trim();
        return String.format(
                Locale.US,
                "$%d.%02d %s",
                cents / 100,
                Math.abs(cents % 100),
                code);
    }

    @Override
    public void onStart() {

        super.onStart();
        startObservingBills();
    }

    @Override
    public void onStop() {

        super.onStop();
        stopObservingBills();
    }

    @Override
    public void onDestroyView() {

        super.onDestroyView();
        stopObservingBills();
        binding = null;
    }
}
