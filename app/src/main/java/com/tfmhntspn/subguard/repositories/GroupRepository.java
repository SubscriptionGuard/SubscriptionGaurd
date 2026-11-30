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
import java.util.List;
import java.util.Map;
import java.util.Set;

public class GroupRepository {

    private final DatabaseReference groupsRef =
            FirebaseDatabase.getInstance()
                    .getReference("connectionGroups");

    // Group information
    public static class Group {

        public String id;
        public String name;
        public List<String> members = new ArrayList<>();

        public Group(String id, String name) {
            this.id = id;
            this.name = name;
        }
    }

    // Callback for creating or changing a group
    public interface Callback {
        void success();
        void failure(String error);
    }

    // Callback for loading groups
    public interface LoadCallback {
        void loaded(List<Group> groups);
        void failed(String error);
    }

    public interface GroupCallback {
        void loaded(Group group);
        void failed(String error);
    }

    public interface ListenerHandle {
        void remove();
    }

    public ListenerHandle observeGroup(String groupId, GroupCallback callback) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || groupId == null || groupId.isEmpty()) {
            callback.failed("Please sign in and select a group.");
            return () -> {};
        }
        DatabaseReference ref = groupsRef.child(user.getUid()).child(groupId);
        boolean[] removed = {false};
        ValueEventListener listener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (removed[0]) return;
                String name = snapshot.child("name").getValue(String.class);
                if (name == null) {
                    callback.failed("Group not found.");
                    return;
                }
                Group group = new Group(groupId, name);
                for (DataSnapshot member : snapshot.child("members").getChildren()) {
                    if (Boolean.TRUE.equals(member.getValue(Boolean.class))
                            && member.getKey() != null) {
                        group.members.add(member.getKey());
                    }
                }
                callback.loaded(group);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (!removed[0]) {
                    callback.failed(error.getMessage());
                }
            }
        };
        ref.addValueEventListener(listener);
        return () -> {
            if (removed[0]) return;
            removed[0] = true;
            ref.removeEventListener(listener);
        };
    }

    public ListenerHandle observeList(LoadCallback callback) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            callback.failed("Please sign in.");
            return () -> {};
        }
        DatabaseReference ref = groupsRef.child(user.getUid());
        boolean[] removed = {false};
        ValueEventListener listener = new ValueEventListener() {
            @Override
            public void onDataChange(@NonNull DataSnapshot snapshot) {
                if (removed[0]) return;
                List<Group> groups = new ArrayList<>();
                for (DataSnapshot groupSnapshot : snapshot.getChildren()) {
                    String groupId = groupSnapshot.getKey();
                    String name = groupSnapshot.child("name").getValue(String.class);
                    if (groupId == null || name == null) continue;
                    Group group = new Group(groupId, name);
                    for (DataSnapshot member : groupSnapshot.child("members").getChildren()) {
                        if (Boolean.TRUE.equals(member.getValue(Boolean.class))
                                && member.getKey() != null) {
                            group.members.add(member.getKey());
                        }
                    }
                    groups.add(group);
                }
                callback.loaded(groups);
            }

            @Override
            public void onCancelled(@NonNull DatabaseError error) {
                if (!removed[0]) {
                    callback.failed(error.getMessage());
                }
            }
        };
        ref.addValueEventListener(listener);
        return () -> {
            if (removed[0]) return;
            removed[0] = true;
            ref.removeEventListener(listener);
        };
    }

    public void get(String groupId, GroupCallback callback) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || groupId == null || groupId.isEmpty()) {
            callback.failed("Please sign in and select a group.");
            return;
        }
        groupsRef.child(user.getUid()).child(groupId)
                .addListenerForSingleValueEvent(new ValueEventListener() {
                    @Override public void onDataChange(@NonNull DataSnapshot snapshot) {
                        String name = snapshot.child("name").getValue(String.class);
                        if (name == null) {
                            callback.failed("Group not found.");
                            return;
                        }
                        Group group = new Group(groupId, name);
                        for (DataSnapshot member : snapshot.child("members").getChildren()) {
                            if (Boolean.TRUE.equals(member.getValue(Boolean.class))
                                    && member.getKey() != null) group.members.add(member.getKey());
                        }
                        callback.loaded(group);
                    }
                    @Override public void onCancelled(@NonNull DatabaseError error) {
                        callback.failed(error.getMessage());
                    }
                });
    }

    public void rename(String groupId, String name, Callback callback) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        String trimmed = name == null ? "" : name.trim();
        if (user == null || groupId == null || groupId.isEmpty()
                || trimmed.isEmpty() || trimmed.length() > 60) {
            callback.failure("Enter a group name (1–60 characters).");
            return;
        }
        groupsRef.child(user.getUid()).child(groupId).child("name")
                .setValue(trimmed)
                .addOnSuccessListener(ignored -> callback.success())
                .addOnFailureListener(error -> callback.failure(error.getMessage()));
    }

    public void setMember(String groupId, String memberUid, boolean included, Callback callback) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null || groupId == null || groupId.isEmpty()
                || memberUid == null || memberUid.isEmpty()
                || memberUid.equals(user.getUid())) {
            callback.failure("Invalid group member.");
            return;
        }
        DatabaseReference member = groupsRef.child(user.getUid()).child(groupId)
                .child("members").child(memberUid);
        (included ? member.setValue(true) : member.removeValue())
                .addOnSuccessListener(ignored -> callback.success())
                .addOnFailureListener(error -> callback.failure(error.getMessage()));
    }

    // CREATE GROUP

    public void create(
            String groupName,
            List<String> memberIds,
            Callback callback) {

        FirebaseUser user =
                FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) {
            callback.failure("Please sign in.");
            return;
        }

        String name = groupName == null
                ? ""
                : groupName.trim();

        if (name.isEmpty() || name.length() > 60) {
            callback.failure("Enter a group name (1–60 characters).");
            return;
        }

        String uid = user.getUid();

        DatabaseReference newGroup =
                groupsRef.child(uid).push();

        if (newGroup.getKey() == null) {
            callback.failure("Could not create group.");
            return;
        }

        Map<String, Object> data = new HashMap<>();

        data.put("name", name);
        data.put("createdAt", ServerValue.TIMESTAMP);

        Map<String, Boolean> members = new HashMap<>();

        // Include the group creator.
        members.put(uid, true);

        if (memberIds != null) {

            for (String memberId : memberIds) {

                if (memberId != null && !memberId.trim().isEmpty()) {
                    members.put(memberId, true);
                }
            }
        }

        data.put("members", members);

        newGroup.setValue(data)
                .addOnSuccessListener(unused ->
                        callback.success())
                .addOnFailureListener(error ->
                        callback.failure(error.getMessage()));
    }

    // --------------------------------------------------
    // LOAD MY GROUPS
    // --------------------------------------------------

    public void list(LoadCallback callback) {

        FirebaseUser user =
                FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) {
            callback.failed("Please sign in.");
            return;
        }

        groupsRef.child(user.getUid())
                .addListenerForSingleValueEvent(
                        new ValueEventListener() {

                            @Override
                            public void onDataChange(
                                    @NonNull DataSnapshot snapshot) {

                                List<Group> groups = new ArrayList<>();

                                for (DataSnapshot groupSnapshot
                                        : snapshot.getChildren()) {

                                    String groupId = groupSnapshot.getKey();

                                    String name = groupSnapshot
                                            .child("name")
                                            .getValue(String.class);

                                    if (groupId == null || name == null) {
                                        continue;
                                    }

                                    Group group = new Group(groupId, name);

                                    for (DataSnapshot member :
                                            groupSnapshot.child("members")
                                                    .getChildren()) {

                                        Boolean included =
                                                member.getValue(Boolean.class);

                                        if (Boolean.TRUE.equals(included)
                                                && member.getKey() != null) {

                                            group.members.add(member.getKey());
                                        }
                                    }

                                    groups.add(group);
                                }

                                callback.loaded(groups);
                            }

                            @Override
                            public void onCancelled(
                                    @NonNull DatabaseError error) {

                                callback.failed(error.getMessage());
                            }
                        });
    }

    // DELETE GROUP

    public void delete(String groupId, Callback callback) {

        FirebaseUser user =
                FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) {
            callback.failure("Please sign in.");
            return;
        }

        if (groupId == null || groupId.isEmpty()) {
            callback.failure("Invalid group.");
            return;
        }

        groupsRef.child(user.getUid())
                .child(groupId)
                .removeValue()
                .addOnSuccessListener(unused ->
                        callback.success())
                .addOnFailureListener(error ->
                        callback.failure(error.getMessage()));
    }
}
