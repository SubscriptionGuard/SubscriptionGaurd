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
        card.setPadding(18, 18, 18, 18);

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(-1, -2);

        params.bottomMargin = 12;
        card.setLayoutParams(params);

        String name = bill.subscriptionName == null
                ? "Shared subscription"
                : bill.subscriptionName;

        LinearLayout header = new LinearLayout(requireContext());
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.TOP);
        card.addView(header);

        LinearLayout details = new LinearLayout(requireContext());
        details.setOrientation(LinearLayout.VERTICAL);
        details.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        header.addView(details);

        addLine(details, name + " · " + money(bill.amountCents), true);

        String approval = bill.allApproved()
                ? "Active · all approved"
                : bill.approvals.containsValue("declined")
                  ? "Declined by a participant"
                  : "Waiting for approval";

        addLine(details, approval, false);

        Long myShare = bill.shares.get(myUid);

        if (myShare != null) {
            addLine(details, "Your share: " + money(myShare), false);
        }

        if (!bill.allApproved()) {

            if ("pending".equals(bill.approvals.get(myUid))) {

                LinearLayout actions = new LinearLayout(requireContext());
                actions.setOrientation(LinearLayout.VERTICAL);
                header.addView(actions);
                action(actions, "Approve",
                        () -> decide(bill.id, "approved"));

                action(actions, "Decline",
                        () -> decide(bill.id, "declined"));
            }

        } else {

            if (!myUid.equals(bill.payerId)) {

                boolean confirmed =
                        "yes".equals(bill.confirmed.get(myUid));

                boolean reported =
                        "yes".equals(bill.paidReports.get(myUid));

                addLine(
                        card,
                        confirmed
                                ? "Payment confirmed"
                                : reported
                                  ? "Marked sent; awaiting payer confirmation"
                                  : "Payment not reported",
                        false);

                if (!reported) {
                    action(card, "I sent payment",
                            () -> updatePaid(bill.id, null));
                }

            } else {

                for (Map.Entry<String, Long> share
                        : bill.shares.entrySet()) {

                    String other = share.getKey();

                    if (other.equals(myUid)) continue;

                    TextView person = addLine(
                            card,
                            "Participant: " + money(share.getValue())
                                    + " · "
                                    + ("yes".equals(bill.confirmed.get(other))
                                    ? "Paid" : "Outstanding"),
                            false);

                    profiles.load(other, (uid, userName, id) -> {

                        if (binding != null) {

                            person.setText(
                                    userName + ": "
                                            + money(share.getValue())
                                            + " · "
                                            + ("yes".equals(
                                            bill.confirmed.get(other))
                                            ? "Paid" : "Outstanding"));
                        }
                    });

                    if ("yes".equals(bill.paidReports.get(other))
                            && !"yes".equals(bill.confirmed.get(other))) {

                        action(card, "Confirm payment received",
                                () -> updatePaid(bill.id, other));
                    }

                    if (!"yes".equals(bill.confirmed.get(other))) {

                        action(card, "Share reminder",
                                () -> sendReminder(
                                        bill, other, share.getValue()));
                    }
                }
            }
        }

        if (myUid.equals(bill.ownerId)) {
            TextView menu = new TextView(requireContext());
            menu.setText("☰");
            menu.setTextSize(20);
            menu.setContentDescription("Shared subscription options");
            menu.setGravity(Gravity.CENTER);
            menu.setPadding(14, 6, 14, 6);
            menu.setBackgroundResource(R.drawable.bg_pill_elevated);
            header.addView(menu);
            String deleteLabel = bill.allApproved() ? "Delete split" : "Cancel split";
            menu.setOnClickListener(v -> new AlertDialog.Builder(requireContext())
                    .setTitle(name)
                    .setItems(new String[]{"Edit split", deleteLabel}, (dialog, which) -> {
                        if (which == 0) {
                            openEditSplit(bill);
                        } else {
                            confirmDeleteSplit(bill, name);
                        }
                    })
                    .show());
        }

        binding.layoutSharedBills.addView(card);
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
                            + " is " + money(amount)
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
            boolean heading) {

        TextView text = new TextView(requireContext());

        text.setText(content);
        text.setTextSize(heading ? 16 : 13);

        text.setTextColor(ContextCompat.getColor(
                requireContext(),
                heading
                        ? R.color.text_primary
                        : R.color.text_secondary));

        if (heading) {
            text.setTypeface(null, 1);
        }

        text.setPadding(4, 6, 4, 6);
        parent.addView(text);

        return text;
    }

    private void action(
            LinearLayout parent,
            String label,
            Runnable click) {

        TextView button = new TextView(requireContext());

        boolean destructive =
                label.toLowerCase(Locale.ROOT).contains("decline");

        boolean primary =
                label.toLowerCase(Locale.ROOT).contains("approve")
                        || label.toLowerCase(Locale.ROOT)
                        .contains("confirm");

        button.setText(label);
        button.setTextSize(13);
        button.setTypeface(
                null,
                android.graphics.Typeface.BOLD);

        button.setGravity(Gravity.CENTER);

        button.setMinHeight(
                (int) (40 *
                        getResources().getDisplayMetrics().density));

        button.setPadding(20, 10, 20, 10);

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

        params.topMargin =
                (int) (7 * getResources()
                        .getDisplayMetrics().density);

        button.setLayoutParams(params);

        parent.addView(button);

        button.setOnClickListener(v -> click.run());
    }

    private String money(long cents) {

        return String.format(
                Locale.US,
                "$%d.%02d",
                cents / 100,
                cents % 100);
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
