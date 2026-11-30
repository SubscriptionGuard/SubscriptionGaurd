package com.tfmhntspn.subguard.repositories;

import androidx.annotation.NonNull;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class SharedBillRepository {

    private final DatabaseReference root =
            FirebaseDatabase.getInstance().getReference();

    public interface Callback {
        void success();

        void failure(String message);
    }

    public interface ListCallback {
        void loaded(List<Bill> bills);

        void failed(String error);
    }

    public interface ListenerHandle {
        void remove();
    }

    public static class Bill {

        public String id;
        public String ownerId;
        public String payerId;
        public String subscriptionId;
        public String subscriptionName;
        public String currency;
        public String billingCycle;

        public long amountCents;

        public final Map<String, Long> shares = new LinkedHashMap<>();
        public final Map<String, String> approvals = new HashMap<>();
        public final Map<String, String> paidReports = new HashMap<>();
        public final Map<String, String> confirmed = new HashMap<>();

        public boolean allApproved() {

            if (approvals.isEmpty()) return false;

            for (String status : approvals.values()) {

                if (!"approved".equals(status)) {
                    return false;
                }
            }

            return true;
        }
    }

    public void create(
            String subscriptionId,
            String subscriptionName,
            String currency,
            String billingCycle,
            long totalCents,
            Map<String, Long> shares,
            Callback callback) {

        FirebaseUser currentUser =
                FirebaseAuth.getInstance().getCurrentUser();

        if (currentUser == null) {
            callback.failure("Please sign in.");
            return;
        }

        String uid = currentUser.getUid();

        if (subscriptionId == null
                || subscriptionId.isEmpty()
                || subscriptionName == null
                || subscriptionName.trim().isEmpty()
                || shares == null
                || shares.size() < 2
                || !shares.containsKey(uid)
                || totalCents <= 0) {

            callback.failure("Invalid shared subscription.");
            return;
        }

        long allocated = 0;

        try {

            for (Long amount : shares.values()) {

                if (amount == null || amount < 0) {
                    callback.failure("Invalid split amount.");
                    return;
                }

                allocated = Math.addExact(allocated, amount);
            }

        } catch (ArithmeticException e) {

            callback.failure("Split amount is too large.");
            return;
        }

        if (allocated != totalCents) {

            callback.failure(
                    "Split amounts must equal the subscription total.");
            return;
        }

        DatabaseReference newBill =
                root.child("sharedBills").push();

        String billId = newBill.getKey();

        if (billId == null) {
            callback.failure("Unable to create bill ID.");
            return;
        }

        Map<String, Object> billData = new HashMap<>();

        billData.put("ownerId", uid);
        billData.put("payerId", uid);
        billData.put("subscriptionId", subscriptionId);
        billData.put("subscriptionName", subscriptionName);
        billData.put("currency",
                currency == null ? "CAD" : currency);
        billData.put("billingCycle",
                billingCycle == null ? "Monthly" : billingCycle);
        billData.put("totalCents", totalCents);
        billData.put("shares", shares);
        billData.put("createdAt", ServerValue.TIMESTAMP);

        Map<String, Object> approvals = new HashMap<>();

        for (String participantUid : shares.keySet()) {

            Map<String, Object> approval = new HashMap<>();

            approval.put(
                    "status",
                    participantUid.equals(uid)
                            ? "approved"
                            : "pending");

            approvals.put(participantUid, approval);
        }

        billData.put("approvals", approvals);

        // First save the bill itself.
        newBill.setValue(billData)
                .addOnSuccessListener(unused -> {

                    // The userBills rules require sharedBills
                    // to exist before these entries are written.
                    Map<String, Object> indexes = new HashMap<>();

                    for (String participantUid : shares.keySet()) {

                        indexes.put(
                                "userBills/"
                                        + participantUid
                                        + "/"
                                        + billId,
                                true);
                    }

                    root.updateChildren(indexes)
                            .addOnSuccessListener(result ->
                                    callback.success())
                            .addOnFailureListener(error ->
                                    callback.failure(
                                            "Bill was saved, but participant "
                                                    + "indexes failed: "
                                                    + error.getMessage()));
                })
                .addOnFailureListener(error ->
                        callback.failure(error.getMessage()));
    }

    // Edit a shared bill before any payment has been recorded. Changes
    // invalidate earlier approvals and must be approved again.
    public void update(String billId, Map<String, Long> shares, Callback callback) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || billId == null || billId.isEmpty() || shares == null) {
            callback.failure("Invalid edit request.");
            return;
        }
        String uid = user.getUid();
        DatabaseReference billRef = root.child("sharedBills").child(billId);
        billRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!uid.equals(snapshot.child("ownerId").getValue(String.class))) {
                    callback.failure("Only the owner can edit this split.");
                    return;
                }
                if (snapshot.child("payments").exists()) {
                    callback.failure("This split has payment activity. Create a new bill for changes.");
                    return;
                }
                Long total = snapshot.child("totalCents").getValue(Long.class);
                if (total == null || total <= 0 || shares.size() < 2 || !shares.containsKey(uid)) {
                    callback.failure("Invalid participants or total.");
                    return;
                }
                long sum = 0;
                try {
                    for (Long value : shares.values()) {
                        if (value == null || value < 0) throw new ArithmeticException();
                        sum = Math.addExact(sum, value);
                    }
                } catch (ArithmeticException ex) {
                    callback.failure("Invalid share amount.");
                    return;
                }
                if (sum != total) {
                    callback.failure("Shares must equal the subscription total.");
                    return;
                }
                Map<String, Object> approvals = new HashMap<>();
                for (String member : shares.keySet()) {
                    Map<String, String> approval = new HashMap<>();
                    approval.put("status", member.equals(uid) ? "approved" : "pending");
                    approvals.put(member, approval);
                }
                Map<String, Object> billUpdates = new HashMap<>();
                billUpdates.put("shares", shares);
                billUpdates.put("approvals", approvals);
                Map<String, Object> indexUpdates = new HashMap<>();
                for (DataSnapshot member : snapshot.child("shares").getChildren()) {
                    String oldUid = member.getKey();
                    if (oldUid != null && !shares.containsKey(oldUid)) {
                        indexUpdates.put("userBills/" + oldUid + "/" + billId, null);
                    }
                }
                for (String newUid : shares.keySet()) {
                    if (!snapshot.child("shares").hasChild(newUid)) {
                        indexUpdates.put("userBills/" + newUid + "/" + billId, true);
                    }
                }
                // Write the changed shares first. Security rules for userBills
                // inspect the persisted sharedBills membership.
                billRef.updateChildren(billUpdates)
                        .addOnSuccessListener(unused -> {
                            if (indexUpdates.isEmpty()) {
                                callback.success();
                            } else {
                                root.updateChildren(indexUpdates)
                                        .addOnSuccessListener(result -> callback.success())
                                        .addOnFailureListener(error -> callback.failure(
                                                "Split updated, but member indexes could not be synchronized: "
                                                        + error.getMessage()));
                            }
                        })
                        .addOnFailureListener(error -> callback.failure(error.getMessage()));
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                callback.failure(error.getMessage());
            }
        });
    }

    // Delete or cancel a shared bill. Only the bill owner may delete it.
    public void delete(String billId, Callback callback) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || billId == null || billId.isEmpty()) {
            callback.failure("Invalid delete request.");
            return;
        }
        String uid = user.getUid();
        DatabaseReference billRef = root.child("sharedBills").child(billId);
        billRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!snapshot.exists()) {
                    root.child("userBills").child(uid).child(billId).removeValue();
                    callback.success();
                    return;
                }
                if (!uid.equals(snapshot.child("ownerId").getValue(String.class))) {
                    callback.failure("Only the owner can delete this split.");
                    return;
                }

                Map<String, Object> indexRemovals = new HashMap<>();
                indexRemovals.put("userBills/" + uid + "/" + billId, null);
                for (DataSnapshot member : snapshot.child("shares").getChildren()) {
                    String memberUid = member.getKey();
                    if (memberUid != null && !memberUid.isEmpty()) {
                        indexRemovals.put("userBills/" + memberUid + "/" + billId, null);
                    }
                }

                // Try removing participant indexes while sharedBills/{billId} still exists
                // (in case userBills rules check sharedBills/{billId}/ownerId).
                root.updateChildren(indexRemovals)
                        .addOnSuccessListener(unused ->
                                billRef.removeValue()
                                        .addOnSuccessListener(result -> callback.success())
                                        .addOnFailureListener(error ->
                                                callback.failure(error.getMessage())))
                        .addOnFailureListener(indexError ->
                                // Fallback: remove the bill first, then best-effort clean indexes.
                                billRef.removeValue()
                                        .addOnSuccessListener(unused ->
                                                root.updateChildren(indexRemovals)
                                                        .addOnSuccessListener(r -> callback.success())
                                                        .addOnFailureListener(e -> {
                                                            root.child("userBills")
                                                                    .child(uid)
                                                                    .child(billId)
                                                                    .removeValue();
                                                            callback.success();
                                                        }))
                                        .addOnFailureListener(error ->
                                                callback.failure(error.getMessage())));
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                callback.failure(error.getMessage());
            }
        });
    }

    public void listMyBills(ListCallback callback) {

        FirebaseUser user =
                FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) {
            callback.failed("Please sign in.");
            return;
        }

        root.child("userBills")
                .child(user.getUid())
                .addListenerForSingleValueEvent(
                        new ValueEventListener() {

                            @Override
                            public void onDataChange(
                                    @NonNull DataSnapshot snapshot) {

                                List<String> billIds = new ArrayList<>();

                                for (DataSnapshot child :
                                        snapshot.getChildren()) {

                                    if (Boolean.TRUE.equals(
                                            child.getValue(Boolean.class))) {

                                        billIds.add(child.getKey());
                                    }
                                }

                                if (billIds.isEmpty()) {

                                    callback.loaded(new ArrayList<>());
                                    return;
                                }

                                List<Bill> results = new ArrayList<>();

                                int[] remaining = {billIds.size()};

                                String[] firstError = {null};

                                for (String billId : billIds) {

                                    root.child("sharedBills")
                                            .child(billId)
                                            .addListenerForSingleValueEvent(
                                                    new ValueEventListener() {

                                                        @Override
                                                        public void onDataChange(
                                                                @NonNull DataSnapshot billSnapshot) {

                                                            if (billSnapshot.exists()) {

                                                                results.add(
                                                                        parseBill(
                                                                                billSnapshot));
                                                            }

                                                            finish();
                                                        }

                                                        @Override
                                                        public void onCancelled(
                                                                @NonNull DatabaseError error) {

                                                            if (firstError[0] == null) {
                                                                firstError[0] =
                                                                        error.getMessage();
                                                            }

                                                            finish();
                                                        }

                                                        private void finish() {

                                                            remaining[0]--;

                                                            if (remaining[0] == 0) {

                                                                if (firstError[0] != null) {
                                                                    callback.failed(
                                                                            firstError[0]);
                                                                } else {
                                                                    callback.loaded(results);
                                                                }
                                                            }
                                                        }
                                                    });
                                }
                            }

                            @Override
                            public void onCancelled(
                                    @NonNull DatabaseError error) {

                                callback.failed(error.getMessage());
                            }
                        });
    }

    public ListenerHandle observeMyBills(ListCallback callback) {

        FirebaseUser user =
                FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) {
            callback.failed("Please sign in.");
            return () -> {};
        }

        DatabaseReference userBillsRef = root.child("userBills").child(user.getUid());
        Map<String, ValueEventListener> billListeners = new HashMap<>();
        Map<String, Bill> currentBills = new LinkedHashMap<>();
        Set<String> pendingInitial = new HashSet<>();
        boolean[] removed = {false};

        Runnable emit = () -> {
            if (!removed[0] && pendingInitial.isEmpty()) {
                callback.loaded(new ArrayList<>(currentBills.values()));
            }
        };

        ValueEventListener indexListener = new ValueEventListener() {

            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (removed[0]) return;

                Set<String> activeIds = new LinkedHashSet<>();
                for (DataSnapshot child : snapshot.getChildren()) {
                    if (Boolean.TRUE.equals(child.getValue(Boolean.class))
                            && child.getKey() != null) {
                        activeIds.add(child.getKey());
                    }
                }

                // Detach listeners for bills no longer in userBills
                Iterator<Map.Entry<String, ValueEventListener>> it =
                        billListeners.entrySet().iterator();
                while (it.hasNext()) {
                    Map.Entry<String, ValueEventListener> entry = it.next();
                    String billId = entry.getKey();
                    if (!activeIds.contains(billId)) {
                        root.child("sharedBills").child(billId)
                                .removeEventListener(entry.getValue());
                        it.remove();
                        currentBills.remove(billId);
                        pendingInitial.remove(billId);
                    }
                }

                if (activeIds.isEmpty()) {
                    currentBills.clear();
                    pendingInitial.clear();
                    callback.loaded(new ArrayList<>());
                    return;
                }

                // Preserve active ordering and attach listeners for newly added bills
                Map<String, Bill> reordered = new LinkedHashMap<>();
                for (String billId : activeIds) {
                    if (currentBills.containsKey(billId)) {
                        reordered.put(billId, currentBills.get(billId));
                    }
                }
                currentBills.clear();
                currentBills.putAll(reordered);

                for (String billId : activeIds) {
                    if (billListeners.containsKey(billId)) continue;

                    pendingInitial.add(billId);
                    ValueEventListener billListener = new ValueEventListener() {
                        @Override
                        public void onDataChange(@NonNull DataSnapshot billSnapshot) {
                            if (removed[0]) return;
                            pendingInitial.remove(billId);
                            if (billSnapshot.exists()) {
                                currentBills.put(billId, parseBill(billSnapshot));
                            } else {
                                currentBills.remove(billId);
                            }
                            emit.run();
                        }

                        @Override
                        public void onCancelled(@NonNull DatabaseError error) {
                            if (removed[0]) return;
                            // If a participant was just removed from a bill, drop it cleanly
                            // rather than failing the entire list.
                            pendingInitial.remove(billId);
                            currentBills.remove(billId);
                            ValueEventListener detached = billListeners.remove(billId);
                            if (detached != null) {
                                root.child("sharedBills").child(billId)
                                        .removeEventListener(detached);
                            }
                            emit.run();
                        }
                    };

                    billListeners.put(billId, billListener);
                    root.child("sharedBills").child(billId)
                            .addValueEventListener(billListener);
                }

                emit.run();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (!removed[0]) {
                    callback.failed(error.getMessage());
                }
            }
        };

        userBillsRef.addValueEventListener(indexListener);

        return () -> {
            if (removed[0]) return;
            removed[0] = true;
            userBillsRef.removeEventListener(indexListener);
            for (Map.Entry<String, ValueEventListener> entry : billListeners.entrySet()) {
                root.child("sharedBills").child(entry.getKey())
                        .removeEventListener(entry.getValue());
            }
            billListeners.clear();
            currentBills.clear();
            pendingInitial.clear();
        };
    }


    public void decide(
            String billId,
            String decision,
            Callback callback) {

        FirebaseUser user =
                FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) {
            callback.failure("Please sign in.");
            return;
        }

        if (!"approved".equals(decision)
                && !"declined".equals(decision)) {

            callback.failure("Invalid approval decision.");
            return;
        }

        root.child("sharedBills")
                .child(billId)
                .child("approvals")
                .child(user.getUid())
                .child("status")
                .setValue(decision)
                .addOnSuccessListener(unused ->
                        callback.success())
                .addOnFailureListener(error ->
                        callback.failure(error.getMessage()));
    }

    public void reportPaid(
            String billId,
            Callback callback) {

        FirebaseUser user =
                FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) {
            callback.failure("Please sign in.");
            return;
        }

        root.child("sharedBills")
                .child(billId)
                .child("payments")
                .child(user.getUid())
                .child("reportedPaid")
                .setValue("yes")
                .addOnSuccessListener(unused ->
                        callback.success())
                .addOnFailureListener(error ->
                        callback.failure(error.getMessage()));
    }

    public void confirmPaid(
            String billId,
            String participantUid,
            Callback callback) {

        FirebaseUser user =
                FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) {
            callback.failure("Please sign in.");
            return;
        }

        root.child("sharedBills")
                .child(billId)
                .child("payments")
                .child(participantUid)
                .child("confirmedPaid")
                .setValue("yes")
                .addOnSuccessListener(unused ->
                        callback.success())
                .addOnFailureListener(error ->
                        callback.failure(error.getMessage()));
    }

    // Reset payment records to start a new recurring billing cycle while
    // preserving the bill, shares, and approvals.
    public void resetPayments(
            String billId,
            Callback callback) {

        FirebaseUser user =
                FirebaseAuth.getInstance().getCurrentUser();

        if (user == null || billId == null || billId.isEmpty()) {
            callback.failure("Invalid request.");
            return;
        }

        String uid = user.getUid();
        DatabaseReference billRef = root.child("sharedBills").child(billId);
        billRef.addListenerForSingleValueEvent(new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (!snapshot.exists()) {
                    callback.failure("Shared split not found.");
                    return;
                }
                String ownerId = snapshot.child("ownerId").getValue(String.class);
                String payerId = snapshot.child("payerId").getValue(String.class);
                if (!uid.equals(ownerId) && !uid.equals(payerId)) {
                    callback.failure("Only the payer can start a new billing cycle.");
                    return;
                }
                billRef.child("payments")
                        .removeValue()
                        .addOnSuccessListener(unused -> callback.success())
                        .addOnFailureListener(error -> callback.failure(error.getMessage()));
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                callback.failure(error.getMessage());
            }
        });
    }

    private Bill parseBill(DataSnapshot snapshot) {

        Bill bill = new Bill();

        bill.id = snapshot.getKey();

        bill.ownerId = snapshot.child("ownerId")
                .getValue(String.class);

        bill.payerId = snapshot.child("payerId")
                .getValue(String.class);

        bill.subscriptionId = snapshot.child("subscriptionId")
                .getValue(String.class);

        bill.subscriptionName = snapshot.child("subscriptionName")
                .getValue(String.class);

        bill.currency = snapshot.child("currency")
                .getValue(String.class);

        bill.billingCycle = snapshot.child("billingCycle")
                .getValue(String.class);

        Long total = snapshot.child("totalCents")
                .getValue(Long.class);

        bill.amountCents = total == null ? 0 : total;

        for (DataSnapshot share :
                snapshot.child("shares").getChildren()) {

            Long amount = share.getValue(Long.class);

            if (share.getKey() != null && amount != null) {

                bill.shares.put(
                        share.getKey(),
                        amount);
            }
        }

        for (DataSnapshot approval :
                snapshot.child("approvals").getChildren()) {

            String status = approval.child("status")
                    .getValue(String.class);

            if (approval.getKey() != null && status != null) {

                bill.approvals.put(
                        approval.getKey(),
                        status);
            }
        }

        for (DataSnapshot payment :
                snapshot.child("payments").getChildren()) {

            String uid = payment.getKey();

            if (uid == null) continue;

            String reported = payment.child("reportedPaid")
                    .getValue(String.class);

            String confirmed = payment.child("confirmedPaid")
                    .getValue(String.class);

            if (reported != null) {
                bill.paidReports.put(uid, reported);
            }

            if (confirmed != null) {
                bill.confirmed.put(uid, confirmed);
            }
        }

        return bill;
    }
}
