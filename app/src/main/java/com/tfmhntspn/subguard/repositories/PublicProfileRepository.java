package com.tfmhntspn.subguard.repositories;

import androidx.annotation.NonNull;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.*;

import java.util.HashMap;
import java.util.Map;

public class PublicProfileRepository {

    private final DatabaseReference db =
            FirebaseDatabase.getInstance().getReference();

    public interface Callback {
        void onLoaded(String uid, String name, String publicId);
    }

    public void publishCurrentUser() {

        FirebaseUser user =
                FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) return;

        String uid = user.getUid();

        db.child("users")
                .child(uid)
                .addListenerForSingleValueEvent(
                        new ValueEventListener() {

                            @Override
                            public void onDataChange(
                                    @NonNull DataSnapshot snapshot) {

                                String publicId = snapshot.child("publicId")
                                        .getValue(String.class);

                                String name = snapshot.child("name")
                                        .getValue(String.class);

                                if (publicId == null
                                        || !publicId.matches(
                                        "SG-[A-Z0-9]{6}")) {
                                    return;
                                }

                                Map<String, Object> values =
                                        new HashMap<>();

                                values.put("publicId", publicId);

                                String displayName =
                                        name == null ? "" : name.trim();

                                if (displayName.isEmpty()
                                        && user.getDisplayName() != null) {

                                    displayName =
                                            user.getDisplayName().trim();
                                }

                                if (displayName.isEmpty()) {
                                    displayName = "Member " + publicId;
                                }

                                values.put(
                                        "name",
                                        displayName.length() > 80
                                                ? displayName.substring(0, 80)
                                                : displayName);

                                db.child("publicProfiles")
                                        .child(uid)
                                        .setValue(values);
                            }

                            @Override
                            public void onCancelled(
                                    @NonNull DatabaseError error) {
                            }
                        });
    }

    public void load(String uid, Callback callback) {

        db.child("publicProfiles")
                .child(uid)
                .addListenerForSingleValueEvent(
                        new ValueEventListener() {

                            @Override
                            public void onDataChange(
                                    @NonNull DataSnapshot snapshot) {

                                String name = snapshot.child("name")
                                        .getValue(String.class);

                                String id = snapshot.child("publicId")
                                        .getValue(String.class);

                                String publicId =
                                        id == null ? "" : id;

                                String label =
                                        name == null ? "" : name.trim();

                                if (label.isEmpty()) {

                                    label = publicId.isEmpty()
                                            ? "Unknown User"
                                            : "Member " + publicId;
                                }

                                callback.onLoaded(
                                        uid,
                                        label,
                                        publicId);
                            }

                            @Override
                            public void onCancelled(@NonNull DatabaseError error) {

                                android.util.Log.e(
                                        "PublicProfileRepository",
                                        "Unable to load profile for UID: " + uid
                                                + " | " + error.getMessage()
                                );

                                callback.onLoaded(uid, "Unable to load user", "");
                            }
                        });
    }
}