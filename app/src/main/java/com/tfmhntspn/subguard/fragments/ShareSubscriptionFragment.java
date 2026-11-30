package com.tfmhntspn.subguard.fragments;

import android.os.Bundle;
import android.view.*;
import android.widget.*;

import androidx.annotation.*;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.firebase.auth.*;
import com.google.firebase.database.*;

import com.tfmhntspn.subguard.R;
import com.tfmhntspn.subguard.adapters.*;
import com.tfmhntspn.subguard.databinding.FragmentShareSubscriptionBinding;
import com.tfmhntspn.subguard.models.*;
import com.tfmhntspn.subguard.repositories.*;
import com.tfmhntspn.subguard.utils.SplitCalculator;

import java.math.BigDecimal;
import java.util.*;

public class ShareSubscriptionFragment extends Fragment {

    private FragmentShareSubscriptionBinding binding;

    private final ConnectionRepository connections =
            new ConnectionRepository();

    private final PublicProfileRepository profiles =
            new PublicProfileRepository();

    private final SharedBillRepository bills =
            new SharedBillRepository();

    private final List<SplitParticipant> participants =
            new ArrayList<>();

    private final List<Subscription> subscriptions =
            new ArrayList<>();

    private final List<ConnectionSelectionAdapter.ConnectionOption>
            allConnections = new ArrayList<>();

    private SplitParticipantAdapter amountsAdapter;
    private ConnectionSelectionAdapter selectionAdapter;
    private SubscriptionChoiceAdapter subscriptionAdapter;

    private Subscription chosen;
    private long priceCents;
    private boolean custom = false;
    private boolean submitting = false;

    private String myUid;
    private SharedBillRepository.Bill editingBill;
    private String editingBillId;
    private Set<String> groupMemberIds;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {

        binding = FragmentShareSubscriptionBinding.inflate(
                inflater, container, false);

        return binding.getRoot();
    }

    @Override
    public void onViewCreated(
            @NonNull View view,
            @Nullable Bundle savedInstanceState) {

        super.onViewCreated(view, savedInstanceState);

        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) {
            Toast.makeText(
                    requireContext(),
                    "Please sign in",
                    Toast.LENGTH_SHORT
            ).show();
            return;
        }

        myUid = user.getUid();
        editingBillId = getArguments() == null ? null
                : getArguments().getString("edit_bill_id");
        ArrayList<String> groupMembers = getArguments() == null ? null
                : getArguments().getStringArrayList("group_member_ids");
        groupMemberIds = groupMembers == null ? null : new HashSet<>(groupMembers);
        profiles.publishCurrentUser();

        binding.btnBack.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigateUp());

        // Saved subscription list
        binding.rvSubscriptionOptions.setLayoutManager(
                new LinearLayoutManager(requireContext()));

        binding.rvSplitParticipants.setNestedScrollingEnabled(false);
        binding.rvSplitParticipants.setHasFixedSize(false);

        subscriptionAdapter = new SubscriptionChoiceAdapter(subscription -> {

            if (editingBill != null && !editingBill.subscriptionId.equals(subscription.getId())) {
                toast("To change the subscription itself, create a new shared bill.");
                subscriptionAdapter.selectById(editingBill.subscriptionId);
                return;
            }

            chosen = subscription;

            try {
                priceCents = BigDecimal.valueOf(subscription.getCost())
                        .movePointRight(2)
                        .longValueExact();
            } catch (ArithmeticException ex) {
                priceCents = 0;
            }

            amountsAdapter.clearCustomAmounts();
            recalculateEqual();
            refreshAllocation();
        });

        binding.rvSubscriptionOptions.setAdapter(subscriptionAdapter);

        binding.etSearchSubscriptions.addTextChangedListener(
                searchWatcher(this::filterSubscriptions));

        binding.etSearchShareConnections.addTextChangedListener(
                searchWatcher(this::filterConnections));

        // Split participants list
        binding.rvSplitParticipants.setLayoutManager(
                new LinearLayoutManager(requireContext()));

        amountsAdapter = new SplitParticipantAdapter(
                this::refreshAllocation);

        binding.rvSplitParticipants.setAdapter(amountsAdapter);

        // Connections list
        binding.rvSelectConnections.setLayoutManager(
                new LinearLayoutManager(requireContext()));

        selectionAdapter = new ConnectionSelectionAdapter(selected -> {

            participants.clear();

            participants.add(
                    new SplitParticipant(myUid, "You", 0));

            for (ConnectionSelectionAdapter.ConnectionOption connection
                    : selected) {

                participants.add(new SplitParticipant(
                        connection.userId,
                        connection.displayName,
                        0));
            }

            amountsAdapter.updateParticipants(participants);

            if (!custom) {
                recalculateEqual();
            }

            refreshAllocation();
        });

        binding.rvSelectConnections.setAdapter(selectionAdapter);

        participants.add(new SplitParticipant(
                myUid, "You", 0));

        amountsAdapter.updateParticipants(participants);

        // Equal split
        binding.btnSplitEqual.setOnClickListener(v -> {

            custom = false;

            binding.btnSplitEqual.setBackgroundResource(
                    R.drawable.bg_pill_green);

            binding.btnSplitCustom.setBackgroundResource(
                    R.drawable.bg_pill_elevated);

            recalculateEqual();
            amountsAdapter.setCustomMode(false);
            refreshAllocation();
        });

        // Custom split
        binding.btnSplitCustom.setOnClickListener(v -> {

            custom = true;

            binding.btnSplitCustom.setBackgroundResource(
                    R.drawable.bg_pill_green);

            binding.btnSplitEqual.setBackgroundResource(
                    R.drawable.bg_pill_elevated);

            amountsAdapter.setCustomMode(true);
            refreshAllocation();
        });

        binding.btnSendForApproval.setOnClickListener(v -> submit());

        if (editingBillId != null) {
            binding.btnSendForApproval.setText("Save split changes");
            loadBillForEdit();
        } else {
            loadSubscriptions();
            loadConnections();
        }
        refreshAllocation();
    }

    private void loadBillForEdit() {
        bills.listMyBills(new SharedBillRepository.ListCallback() {
            @Override
            public void loaded(List<SharedBillRepository.Bill> records) {
                if (binding == null) return;
                for (SharedBillRepository.Bill record : records) {
                    if (editingBillId.equals(record.id)) {
                        if (!myUid.equals(record.ownerId)) {
                            toast("Only the creator can edit this split.");
                            NavHostFragment.findNavController(ShareSubscriptionFragment.this).navigateUp();
                            return;
                        }
                        if (!record.paidReports.isEmpty() || !record.confirmed.isEmpty()) {
                            toast("A payment is already recorded. Create a new bill instead.");
                            NavHostFragment.findNavController(ShareSubscriptionFragment.this).navigateUp();
                            return;
                        }
                        editingBill = record;
                        priceCents = record.amountCents;
                        loadSubscriptions();
                        loadConnections();
                        return;
                    }
                }
                toast("Shared subscription not found.");
                NavHostFragment.findNavController(ShareSubscriptionFragment.this).navigateUp();
            }

            @Override
            public void failed(String error) {
                toast(error);
            }
        });
    }

    private android.text.TextWatcher searchWatcher(Runnable action) {

        return new android.text.TextWatcher() {

            @Override
            public void beforeTextChanged(
                    CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(
                    CharSequence s, int start, int before, int count) {
                action.run();
            }

            @Override
            public void afterTextChanged(
                    android.text.Editable s) {
            }
        };
    }

    private void loadSubscriptions() {

        FirebaseDatabase.getInstance()
                .getReference("subscriptions")
                .child(myUid)
                .addListenerForSingleValueEvent(new ValueEventListener() {

                    @Override
                    public void onDataChange(
                            @NonNull DataSnapshot snapshot) {

                        if (binding == null) return;

                        subscriptions.clear();

                        for (DataSnapshot child : snapshot.getChildren()) {

                            Subscription item =
                                    child.getValue(Subscription.class);

                            if (item == null
                                    || item.getName() == null
                                    || item.getCost() <= 0) {
                                continue;
                            }

                            if (item.getId() == null) {
                                item.setId(child.getKey());
                            }

                            subscriptions.add(item);
                        }

                        subscriptions.sort(
                                (a, b) -> a.getName()
                                        .compareToIgnoreCase(b.getName()));

                        if (editingBill != null) {
                            for (Subscription item : subscriptions) {
                                if (editingBill.subscriptionId.equals(item.getId())) {
                                    chosen = item;
                                    priceCents = editingBill.amountCents;
                                    subscriptionAdapter.selectById(item.getId());
                                    break;
                                }
                            }
                            if (chosen == null) {
                                toast("The original subscription is unavailable.");
                            }
                        }

                        filterSubscriptions();
                    }

                    @Override
                    public void onCancelled(
                            @NonNull DatabaseError error) {
                        toast(error.getMessage());
                    }
                });
    }

    private void filterSubscriptions() {

        if (binding == null || subscriptionAdapter == null) return;

        String term = binding.etSearchSubscriptions
                .getText()
                .toString()
                .trim()
                .toLowerCase(Locale.ROOT);

        List<Subscription> results = new ArrayList<>();

        for (Subscription item : subscriptions) {

            if (item.getName().toLowerCase(Locale.ROOT).contains(term)
                    || (item.getCategory() != null
                    && item.getCategory()
                    .toLowerCase(Locale.ROOT)
                    .contains(term))) {

                results.add(item);
            }
        }

        subscriptionAdapter.update(results);

        binding.tvNoSubscriptions.setVisibility(
                results.isEmpty() ? View.VISIBLE : View.GONE);

        binding.tvNoSubscriptions.setText(
                subscriptions.isEmpty()
                        ? "No saved subscriptions yet. Add one in Subscriptions."
                        : "No subscriptions match your search.");
    }

    private void filterConnections() {

        if (binding == null || selectionAdapter == null) return;

        String term = binding.etSearchShareConnections
                .getText()
                .toString()
                .trim()
                .toLowerCase(Locale.ROOT);

        selectionAdapter.filter(term);

        binding.tvNoShareConnections.setVisibility(
                selectionAdapter.getItemCount() == 0
                        ? View.VISIBLE
                        : View.GONE);

        binding.tvNoShareConnections.setText(
                allConnections.isEmpty()
                        ? "No connections yet. Connect with someone first."
                        : "No connections match your search.");
    }


    private void loadConnections() {

        connections.getAcceptedConnections(
                myUid,
                new ConnectionRepository.LoadRequestsCallback() {

                    @Override
                    public void onSuccess(List<Connection> records) {

                        if (binding == null) return;

                        Map<String, String> userIds =
                                new LinkedHashMap<>();

                        for (Connection connection : records) {

                            String other = myUid.equals(
                                    connection.getSenderId())
                                    ? connection.getReceiverId()
                                    : connection.getSenderId();

                            userIds.put(other, other);
                        }

                        if (userIds.isEmpty()) {

                            allConnections.clear();
                            selectionAdapter.updateConnections(
                                    allConnections);

                            filterConnections();
                            return;
                        }

                        List<ConnectionSelectionAdapter.ConnectionOption>
                                options = new ArrayList<>();

                        int[] remaining = {userIds.size()};

                        for (String other : userIds.keySet()) {

                            profiles.load(other, (id, name, publicId) -> {

                                options.add(
                                        new ConnectionSelectionAdapter.ConnectionOption(
                                                other,
                                                name.equals("Unknown User")
                                                        ? (publicId.isEmpty()
                                                           ? "Unknown User"
                                                           : "Member " + publicId)
                                                        : name,
                                                publicId));

                                if (--remaining[0] == 0
                                        && binding != null) {

                                    allConnections.clear();
                                    allConnections.addAll(options);

                                    allConnections.sort(
                                            (a, b) -> a.displayName
                                                    .compareToIgnoreCase(
                                                            b.displayName));

                                    selectionAdapter.updateConnections(
                                            allConnections);

                                    if (editingBill == null && groupMemberIds != null) {
                                        Set<String> selected = new HashSet<>(groupMemberIds);
                                        selected.remove(myUid);
                                        selectionAdapter.selectUsers(selected);
                                    }

                                    if (editingBill != null) {
                                        Set<String> selected = new HashSet<>(editingBill.shares.keySet());
                                        selected.remove(myUid);
                                        selectionAdapter.selectUsers(selected);
                                        amountsAdapter.setCustomAmounts(editingBill.shares);
                                        long[] equal = SplitCalculator.calculateEqualSplit(
                                                editingBill.amountCents, participants.size());
                                        boolean same = equal.length == participants.size();
                                        for (int i = 0; i < equal.length && same; i++) {
                                            if (editingBill.shares.getOrDefault(
                                                    participants.get(i).getUserId(), -1L) != equal[i]) {
                                                same = false;
                                            }
                                        }
                                        if (!same) binding.btnSplitCustom.performClick();
                                        else binding.btnSplitEqual.performClick();
                                    }

                                    filterConnections();

                                }
                            });
                        }
                    }

                    @Override
                    public void onFailure(String error) {
                        toast(error);
                    }
                });
    }

    private void recalculateEqual() {

        if (participants.isEmpty() || priceCents <= 0) return;

        long[] amounts = SplitCalculator.calculateEqualSplit(
                priceCents,
                participants.size());

        for (int i = 0; i < amounts.length; i++) {

            participants.get(i).setAmountCents(amounts[i]);
        }

        amountsAdapter.updateParticipants(participants);
    }

    private boolean valid() {

        if (chosen == null
                || priceCents <= 0
                || participants.size() < 2) {
            return false;
        }

        if (!custom) return true;

        long[] amounts = amountsAdapter.getCustomAmountsCents();

        return amounts != null
                && SplitCalculator.validateCustomSplit(
                priceCents,
                amounts);
    }

    private void refreshAllocation() {

        if (binding == null || amountsAdapter == null) return;

        boolean ready = valid();

        binding.btnSendForApproval.setEnabled(
                ready && !submitting);

        binding.btnSendForApproval.setAlpha(
                ready && !submitting ? 1f : 0.5f);

        boolean available = chosen != null && priceCents > 0;

        binding.layoutAllocationSummary.setVisibility(
                custom ? View.VISIBLE : View.GONE);

        // Equal split shows each person's calculated amount
        // in the participant RecyclerView.
        if (!custom) {

            binding.tvAllocationStatus.setText(
                    available && participants.size() >= 2
                            ? "Equal shares automatically calculated for "
                              + participants.size() + " people."
                            : "Choose a subscription and at least one connection.");

            return;
        }

        // Custom split shows dynamically allocated amounts.
        long allocated = amountsAdapter.getTotalAllocatedCents();

        binding.tvAllocatedAmount.setText(
                allocated < 0
                        ? "Invalid amount"
                        : money(allocated));

        int color;
        String feedback;

        if (!available) {

            color = R.color.text_primary;

            feedback =
                    "Choose a subscription to see the amount to allocate.";

        } else if (allocated < 0) {

            color = R.color.danger_red;

            feedback =
                    "Enter valid amounts using no more than two decimal places.";

        } else if (allocated > priceCents) {

            color = R.color.danger_red;

            feedback = money(allocated - priceCents)
                    + " over the subscription total";

        } else if (allocated == priceCents) {

            color = R.color.accent_green_text;

            feedback = "Fully allocated — ready to send for approval";

        } else {

            color = R.color.text_primary;

            feedback = money(priceCents - allocated)
                    + " left to allocate";
        }

        int resolvedColor =
                androidx.core.content.ContextCompat.getColor(
                        requireContext(),
                        color);

        binding.tvAllocationFeedback.setText(feedback);
        binding.tvAllocationFeedback.setTextColor(resolvedColor);

        binding.tvAllocatedAmount.setTextColor(resolvedColor);

        binding.tvAllocationStatus.setText(
                ready
                        ? "All shares add up to the subscription cost."
                        : "Enter amounts for everyone, including yourself, before sending.");
    }

    private void submit() {

        if (!valid()) return;

        Map<String, Long> shares = new LinkedHashMap<>();

        long[] customAmounts = custom
                ? amountsAdapter.getCustomAmountsCents()
                : null;

        for (int i = 0; i < participants.size(); i++) {

            SplitParticipant participant = participants.get(i);

            shares.put(
                    participant.getUserId(),
                    custom
                            ? customAmounts[i]
                            : participant.getAmountCents());
        }

        if (submitting) return;

        submitting = true;

        binding.btnSendForApproval.setEnabled(false);

        SharedBillRepository.Callback saveCallback = new SharedBillRepository.Callback() {
            @Override
            public void success() {
                if (binding == null) return;
                toast(editingBill == null ? "Approval invitations sent"
                        : "Split updated. Participants must approve again.");
                NavHostFragment.findNavController(ShareSubscriptionFragment.this).navigateUp();
            }

            @Override
            public void failure(String message) {
                submitting = false;
                if (binding == null) return;
                toast(message);
                refreshAllocation();
            }
        };

        if (editingBill != null) {
            bills.update(editingBill.id, shares, saveCallback);
            return;
        }

        bills.create(
                chosen.getId(),
                chosen.getName(),
                chosen.getCurrency(),
                chosen.getBillingCycle(),
                priceCents,
                shares,
                saveCallback);
    }

    private String money(long cents) {

        return String.format(
                Locale.US,
                "$%d.%02d",
                cents / 100,
                cents % 100);
    }

    private void toast(String message) {

        if (isAdded()) {

            Toast.makeText(
                    requireContext(),
                    message,
                    Toast.LENGTH_LONG
            ).show();
        }
    }

    @Override
    public void onDestroyView() {

        super.onDestroyView();
        binding = null;
    }
}
