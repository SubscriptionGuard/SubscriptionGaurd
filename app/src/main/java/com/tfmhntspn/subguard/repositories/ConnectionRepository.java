package com.tfmhntspn.subguard.repositories;

import androidx.annotation.NonNull;

import com.google.android.gms.tasks.Task;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.Query;
import com.google.firebase.database.ServerValue;
import com.google.firebase.database.ValueEventListener;

import com.tfmhntspn.subguard.models.Connection;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class ConnectionRepository {

    private final DatabaseReference requestsRef;

    public ConnectionRepository() {
        requestsRef = FirebaseDatabase.getInstance()
                .getReference("connectionRequests");
    }

    public interface RequestCallback {
        void onSuccess(String requestId);
        void onFailure(String error);
    }

    public interface LoadRequestsCallback {
        void onSuccess(List<Connection> requests);
        void onFailure(String error);
    }

    public interface ListenerHandle {
        void remove();
    }

    public interface ConnectionsObserver {
        void onUpdate(
                List<Connection> connected,
                List<Connection> received,
                List<Connection> sent);

        void onFailure(String error);
    }

    public ListenerHandle observeConnections(
            String currentUid,
            ConnectionsObserver observer) {

        if (currentUid == null || currentUid.isEmpty()) {
            observer.onFailure("User is not signed in.");
            return () -> {};
        }

        Query outgoingQuery = requestsRef
                .orderByChild("senderId")
                .equalTo(currentUid);

        Query incomingQuery = requestsRef
                .orderByChild("receiverId")
                .equalTo(currentUid);

        final DataSnapshot[] latestOutgoing = {null};
        final DataSnapshot[] latestIncoming = {null};
        final boolean[] removed = {false};

        Runnable emit = () -> {
            if (removed[0] || latestOutgoing[0] == null || latestIncoming[0] == null) {
                return;
            }

            List<Connection> connected = new ArrayList<>();
            List<Connection> received = new ArrayList<>();
            List<Connection> sent = new ArrayList<>();
            Set<String> addedConnected = new HashSet<>();

            for (DataSnapshot child : latestOutgoing[0].getChildren()) {
                String requestId = child.getKey();
                String senderId = child.child("senderId").getValue(String.class);
                String receiverId = child.child("receiverId").getValue(String.class);
                String status = child.child("status").getValue(String.class);

                if (requestId == null || senderId == null || receiverId == null || status == null) {
                    continue;
                }

                if ("pending".equals(status) && currentUid.equals(senderId)) {
                    sent.add(new Connection(requestId, senderId, receiverId, status));
                } else if ("accepted".equals(status)) {
                    String otherUid = currentUid.equals(senderId) ? receiverId : senderId;
                    if (addedConnected.add(otherUid)) {
                        connected.add(new Connection(requestId, senderId, receiverId, status));
                    }
                }
            }

            for (DataSnapshot child : latestIncoming[0].getChildren()) {
                String requestId = child.getKey();
                String senderId = child.child("senderId").getValue(String.class);
                String receiverId = child.child("receiverId").getValue(String.class);
                String status = child.child("status").getValue(String.class);

                if (requestId == null || senderId == null || receiverId == null || status == null) {
                    continue;
                }

                if ("pending".equals(status) && currentUid.equals(receiverId)) {
                    received.add(new Connection(requestId, senderId, receiverId, status));
                } else if ("accepted".equals(status)) {
                    String otherUid = currentUid.equals(senderId) ? receiverId : senderId;
                    if (addedConnected.add(otherUid)) {
                        connected.add(new Connection(requestId, senderId, receiverId, status));
                    }
                }
            }

            observer.onUpdate(connected, received, sent);
        };

        ValueEventListener outgoingListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (removed[0]) return;
                latestOutgoing[0] = snapshot;
                emit.run();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (!removed[0]) {
                    observer.onFailure(error.getMessage());
                }
            }
        };

        ValueEventListener incomingListener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (removed[0]) return;
                latestIncoming[0] = snapshot;
                emit.run();
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (!removed[0]) {
                    observer.onFailure(error.getMessage());
                }
            }
        };

        outgoingQuery.addValueEventListener(outgoingListener);
        incomingQuery.addValueEventListener(incomingListener);

        return () -> {
            if (removed[0]) return;
            removed[0] = true;
            outgoingQuery.removeEventListener(outgoingListener);
            incomingQuery.removeEventListener(incomingListener);
        };
    }

    public void sendConnectionRequest(
            String senderUid,
            String receiverUid,
            RequestCallback callback) {

        if (senderUid == null || senderUid.isEmpty()
                || receiverUid == null || receiverUid.isEmpty()) {

            callback.onFailure("Invalid user information.");
            return;
        }

        if (senderUid.equals(receiverUid)) {
            callback.onFailure(
                    "You cannot send a connection request to yourself.");
            return;
        }

        // Check whether these users are already connected.
        getAcceptedConnections(
                senderUid,
                new LoadRequestsCallback() {

                    @Override
                    public void onSuccess(List<Connection> accepted) {

                        for (Connection connection : accepted) {

                            if (pairMatches(
                                    connection,
                                    senderUid,
                                    receiverUid)) {

                                callback.onFailure(
                                        "You are already connected to this user.");
                                return;
                            }
                        }

                        // Not connected: check pending requests.
                        checkPendingBeforeSend(
                                senderUid,
                                receiverUid,
                                callback);
                    }

                    @Override
                    public void onFailure(String error) {

                        callback.onFailure(
                                "Unable to check existing connections: "
                                        + error);
                    }
                });
    }

    private void checkPendingBeforeSend(
            String senderUid,
            String receiverUid,
            RequestCallback callback) {

        Query outgoing = requestsRef
                .orderByChild("senderId")
                .equalTo(senderUid);

        Query incoming = requestsRef
                .orderByChild("receiverId")
                .equalTo(senderUid);

        final int[] completed = {0};
        final boolean[] finished = {false};

        ValueEventListener listener = new ValueEventListener() {

            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {

                if (finished[0]) return;

                for (DataSnapshot item : snapshot.getChildren()) {

                    String from = item.child("senderId")
                            .getValue(String.class);

                    String to = item.child("receiverId")
                            .getValue(String.class);

                    String status = item.child("status")
                            .getValue(String.class);

                    boolean samePair =
                            (senderUid.equals(from)
                                    && receiverUid.equals(to))
                                    ||
                                    (receiverUid.equals(from)
                                            && senderUid.equals(to));

                    if ("pending".equals(status) && samePair) {

                        finished[0] = true;

                        if (senderUid.equals(from)) {

                            callback.onFailure(
                                    "You already sent this user a request.");

                        } else {

                            callback.onFailure(
                                    "This user already sent you a request. "
                                            + "Check Received.");
                        }

                        return;
                    }
                }

                completed[0]++;

                if (completed[0] == 2 && !finished[0]) {

                    finished[0] = true;

                    createRequest(
                            senderUid,
                            receiverUid,
                            callback);
                }
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {

                if (!finished[0]) {

                    finished[0] = true;

                    callback.onFailure(
                            "Unable to check pending requests: "
                                    + error.getMessage());
                }
            }
        };

        outgoing.addListenerForSingleValueEvent(listener);
        incoming.addListenerForSingleValueEvent(listener);
    }

    private boolean pairMatches(
            Connection connection,
            String first,
            String second) {

        return (
                first.equals(connection.getSenderId())
                        && second.equals(connection.getReceiverId())
        ) || (
                second.equals(connection.getSenderId())
                        && first.equals(connection.getReceiverId())
        );
    }

    private void createRequest(
            String senderUid,
            String receiverUid,
            RequestCallback callback) {

        DatabaseReference newRequestRef = requestsRef.push();

        String requestId = newRequestRef.getKey();

        if (requestId == null) {
            callback.onFailure("Could not generate request ID.");
            return;
        }

        Map<String, Object> requestData = new HashMap<>();

        requestData.put("senderId", senderUid);
        requestData.put("receiverId", receiverUid);
        requestData.put("status", "pending");
        requestData.put("createdAt", ServerValue.TIMESTAMP);

        newRequestRef.setValue(requestData)
                .addOnSuccessListener(unused ->
                        callback.onSuccess(requestId))
                .addOnFailureListener(error ->
                        callback.onFailure(error.getMessage()));
    }

    public void getSentRequests(
            String currentUid,
            LoadRequestsCallback callback) {

        if (currentUid == null || currentUid.isEmpty()) {
            callback.onFailure("User is not signed in.");
            return;
        }

        Query query = requestsRef
                .orderByChild("senderId")
                .equalTo(currentUid);

        query.addListenerForSingleValueEvent(
                new ValueEventListener() {

                    @Override
                    public void onDataChange(
                            @NonNull DataSnapshot snapshot) {

                        List<Connection> requests = new ArrayList<>();

                        for (DataSnapshot child : snapshot.getChildren()) {

                            String requestId = child.getKey();

                            String senderId = child.child("senderId")
                                    .getValue(String.class);

                            String receiverId = child.child("receiverId")
                                    .getValue(String.class);

                            String status = child.child("status")
                                    .getValue(String.class);

                            if (requestId == null
                                    || senderId == null
                                    || receiverId == null
                                    || !"pending".equals(status)) {

                                continue;
                            }

                            requests.add(new Connection(
                                    requestId,
                                    senderId,
                                    receiverId,
                                    status));
                        }

                        callback.onSuccess(requests);
                    }

                    @Override
                    public void onCancelled(
                            @NonNull DatabaseError error) {

                        callback.onFailure(error.getMessage());
                    }
                });
    }

    public void cancelConnectionRequest(
            String requestId,
            String currentUid,
            RequestCallback callback) {

        if (requestId == null || requestId.isEmpty()
                || currentUid == null || currentUid.isEmpty()) {

            callback.onFailure("Invalid request information.");
            return;
        }

        requestsRef.child(requestId)
                .removeValue()
                .addOnSuccessListener(unused ->
                        callback.onSuccess(requestId))
                .addOnFailureListener(error ->
                        callback.onFailure(error.getMessage()));
    }

    public void removeConnection(
            String requestId,
            String currentUid,
            RequestCallback callback) {

        if (requestId == null || requestId.isEmpty()
                || currentUid == null || currentUid.isEmpty()) {

            callback.onFailure("Invalid connection information.");
            return;
        }

        DatabaseReference requestRef =
                requestsRef.child(requestId);

        requestRef.addListenerForSingleValueEvent(
                new ValueEventListener() {

                    @Override
                    public void onDataChange(
                            @NonNull DataSnapshot snapshot) {

                        if (!snapshot.exists()) {
                            callback.onSuccess(requestId);
                            return;
                        }

                        String senderId = snapshot
                                .child("senderId")
                                .getValue(String.class);

                        String receiverId = snapshot
                                .child("receiverId")
                                .getValue(String.class);

                        String status = snapshot
                                .child("status")
                                .getValue(String.class);

                        boolean isMember = currentUid.equals(senderId)
                                || currentUid.equals(receiverId);

                        if (!isMember || !"accepted".equals(status)) {
                            callback.onFailure(
                                    "Connection is no longer active.");
                            return;
                        }

                        requestRef.removeValue()
                                .addOnSuccessListener(unused ->
                                        callback.onSuccess(requestId))
                                .addOnFailureListener(error ->
                                        callback.onFailure(error.getMessage()));
                    }

                    @Override
                    public void onCancelled(
                            @NonNull DatabaseError error) {

                        callback.onFailure(error.getMessage());
                    }
                });
    }

    public void getAcceptedConnections(
            String currentUid,
            LoadRequestsCallback callback) {

        if (currentUid == null || currentUid.isEmpty()) {
            callback.onFailure("User is not signed in.");
            return;
        }

        List<Connection> acceptedConnections =
                new ArrayList<>();

        // Prevent duplicate users in the Connected tab.
        Set<String> addedPeople = new HashSet<>();

        final int[] completedQueries = {0};
        final boolean[] failed = {false};

        Query sentQuery = requestsRef
                .orderByChild("senderId")
                .equalTo(currentUid);

        Query receivedQuery = requestsRef
                .orderByChild("receiverId")
                .equalTo(currentUid);

        ValueEventListener listener = new ValueEventListener() {

            @Override
            public void onDataChange(
                    @NonNull DataSnapshot snapshot) {

                if (failed[0]) return;

                collectAcceptedConnections(
                        snapshot,
                        acceptedConnections,
                        addedPeople,
                        currentUid);

                completedQueries[0]++;

                if (completedQueries[0] == 2) {
                    callback.onSuccess(acceptedConnections);
                }
            }

            @Override
            public void onCancelled(
                    @NonNull DatabaseError error) {

                if (!failed[0]) {

                    failed[0] = true;

                    callback.onFailure(error.getMessage());
                }
            }
        };

        sentQuery.addListenerForSingleValueEvent(listener);
        receivedQuery.addListenerForSingleValueEvent(listener);
    }

    private void collectAcceptedConnections(
            DataSnapshot snapshot,
            List<Connection> results,
            Set<String> addedPeople,
            String currentUid) {

        for (DataSnapshot child : snapshot.getChildren()) {

            String requestId = child.getKey();

            String senderId = child.child("senderId")
                    .getValue(String.class);

            String receiverId = child.child("receiverId")
                    .getValue(String.class);

            String status = child.child("status")
                    .getValue(String.class);

            if (requestId == null
                    || senderId == null
                    || receiverId == null
                    || !"accepted".equals(status)) {

                continue;
            }

            String otherUid = currentUid.equals(senderId)
                    ? receiverId
                    : senderId;

            if (addedPeople.add(otherUid)) {

                results.add(new Connection(
                        requestId,
                        senderId,
                        receiverId,
                        status));
            }
        }
    }

    public void getReceivedRequests(
            String currentUid,
            LoadRequestsCallback callback) {

        if (currentUid == null || currentUid.isEmpty()) {
            callback.onFailure("Please sign in.");
            return;
        }

        requestsRef.orderByChild("receiverId")
                .equalTo(currentUid)
                .addListenerForSingleValueEvent(
                        new ValueEventListener() {

                            @Override
                            public void onDataChange(
                                    @NonNull DataSnapshot snapshot) {

                                List<Connection> requests =
                                        new ArrayList<>();

                                for (DataSnapshot child
                                        : snapshot.getChildren()) {

                                    String requestId = child.getKey();

                                    String senderId = child
                                            .child("senderId")
                                            .getValue(String.class);

                                    String receiverId = child
                                            .child("receiverId")
                                            .getValue(String.class);

                                    String status = child
                                            .child("status")
                                            .getValue(String.class);

                                    if (requestId == null
                                            || senderId == null
                                            || !currentUid.equals(receiverId)
                                            || !"pending".equals(status)) {

                                        continue;
                                    }

                                    requests.add(new Connection(
                                            requestId,
                                            senderId,
                                            receiverId,
                                            status));
                                }

                                callback.onSuccess(requests);
                            }

                            @Override
                            public void onCancelled(
                                    @NonNull DatabaseError error) {

                                callback.onFailure(error.getMessage());
                            }
                        });
    }

    // =========================================================
    // ACCEPT RECEIVED REQUEST
    // =========================================================

    public void acceptConnectionRequest(
            String requestId,
            String currentUid,
            RequestCallback callback) {

        respondToRequest(
                requestId,
                currentUid,
                true,
                callback);
    }

    public void declineConnectionRequest(
            String requestId,
            String currentUid,
            RequestCallback callback) {

        respondToRequest(
                requestId,
                currentUid,
                false,
                callback);
    }

    private void respondToRequest(
            String requestId,
            String currentUid,
            boolean accept,
            RequestCallback callback) {

        if (requestId == null || requestId.isEmpty()
                || currentUid == null || currentUid.isEmpty()) {

            callback.onFailure("Invalid request.");
            return;
        }

        DatabaseReference requestRef =
                requestsRef.child(requestId);

        requestRef.addListenerForSingleValueEvent(
                new ValueEventListener() {

                    @Override
                    public void onDataChange(
                            @NonNull DataSnapshot snapshot) {

                        String receiverId = snapshot
                                .child("receiverId")
                                .getValue(String.class);

                        String status = snapshot
                                .child("status")
                                .getValue(String.class);

                        if (!currentUid.equals(receiverId)
                                || !"pending".equals(status)) {

                            callback.onFailure(
                                    "Request is no longer pending.");
                            return;
                        }

                        Task<Void> task;

                        if (accept) {

                            task = requestRef
                                    .child("status")
                                    .setValue("accepted");

                        } else {

                            task = requestRef.removeValue();
                        }

                        task.addOnSuccessListener(unused ->
                                        callback.onSuccess(requestId))
                                .addOnFailureListener(error ->
                                        callback.onFailure(
                                                error.getMessage()));
                    }

                    @Override
                    public void onCancelled(
                            @NonNull DatabaseError error) {

                        callback.onFailure(error.getMessage());
                    }
                });
    }
}