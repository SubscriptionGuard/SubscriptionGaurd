package com.tfmhntspn.subguard.fragments;

import android.app.AlertDialog;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.tfmhntspn.subguard.R;
import com.tfmhntspn.subguard.databinding.FragmentGroupDetailsBinding;
import com.tfmhntspn.subguard.models.Connection;
import com.tfmhntspn.subguard.repositories.ConnectionRepository;
import com.tfmhntspn.subguard.repositories.GroupRepository;
import com.tfmhntspn.subguard.repositories.PublicProfileRepository;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

public class GroupDetailsFragment extends Fragment {
    private FragmentGroupDetailsBinding binding;
    private final GroupRepository groups = new GroupRepository();
    private final PublicProfileRepository profiles = new PublicProfileRepository();
    private final ConnectionRepository connections = new ConnectionRepository();
    private GroupRepository.Group group;
    private GroupRepository.ListenerHandle groupHandle;
    private boolean deleting = false;
    private String groupId;
    private String myUid;

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup parent,
                             @Nullable Bundle state) {
        binding = FragmentGroupDetailsBinding.inflate(inflater, parent, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
        super.onViewCreated(view, state);
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            toast("Please sign in.");
            return;
        }
        myUid = user.getUid();
        groupId = getArguments() == null ? null : getArguments().getString("group_id");
        binding.btnBack.setOnClickListener(v -> NavHostFragment.findNavController(this).navigateUp());
        binding.btnAddGroupMembers.setOnClickListener(v -> chooseMembers());
        binding.btnRenameGroup.setOnClickListener(v -> rename());
        binding.btnDeleteGroup.setOnClickListener(v -> delete());
        binding.btnShareGroupSubscription.setOnClickListener(v -> share());
    }

    @Override
    public void onStart() {
        super.onStart();
        startObservingGroup();
    }

    @Override
    public void onStop() {
        super.onStop();
        stopObservingGroup();
    }

    private void startObservingGroup() {
        stopObservingGroup();
        if (binding == null || groupId == null || groupId.isEmpty()) return;
        groupHandle = groups.observeGroup(groupId, new GroupRepository.GroupCallback() {
            @Override
            public void loaded(GroupRepository.Group result) {
                if (binding == null) return;
                group = result;
                binding.tvGroupName.setText(group.name);
                binding.tvGroupSummary.setText(group.members.size() + " members");
                binding.layoutGroupMembers.removeAllViews();
                for (String uid : group.members) addMemberRow(uid);
            }

            @Override
            public void failed(String error) {
                if (!deleting) {
                    toast(error);
                }
            }
        });
    }

    private void stopObservingGroup() {
        if (groupHandle != null) {
            groupHandle.remove();
            groupHandle = null;
        }
    }

    private void addMemberRow(String uid) {
        if (binding == null) return;
        LinearLayout row = new LinearLayout(requireContext());
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setPadding(dp(12), dp(12), dp(12), dp(12));
        row.setBackgroundResource(R.drawable.bg_card_rounded);
        LinearLayout.LayoutParams rowParams = new LinearLayout.LayoutParams(-1, -2);
        rowParams.bottomMargin = dp(8);
        binding.layoutGroupMembers.addView(row, rowParams);

        TextView name = new TextView(requireContext());
        name.setText(uid.equals(myUid) ? "You (owner)" : "Loading...");
        name.setTextSize(16);
        row.addView(name, new LinearLayout.LayoutParams(0, -2, 1));
        if (!uid.equals(myUid)) {
            TextView remove = new TextView(requireContext());
            remove.setText("Remove");
            remove.setPadding(dp(12), 0, 0, 0);
            remove.setClickable(true);
            row.addView(remove);
            remove.setOnClickListener(v -> new AlertDialog.Builder(requireContext())
                    .setTitle("Remove member?")
                    .setMessage("Remove " + name.getText() + " from this group?")
                    .setNegativeButton("Cancel", null)
                    .setPositiveButton("Remove", (d, w) -> groups.setMember(groupId, uid,
                            false, callback("Member removed."))).show());
            profiles.load(uid, (id, displayName, publicId) -> {
                if (binding != null) name.setText(displayName);
            });
        }
    }

    private void chooseMembers() {
        if (group == null) return;
        connections.getAcceptedConnections(myUid, new ConnectionRepository.LoadRequestsCallback() {
            @Override
            public void onSuccess(List<Connection> records) {
                if (binding == null) return;
                Set<String> available = new LinkedHashSet<>();
                for (Connection connection : records) {
                    String other = myUid.equals(connection.getSenderId())
                            ? connection.getReceiverId() : connection.getSenderId();
                    if (other != null && !other.equals(myUid) && !group.members.contains(other))
                        available.add(other);
                }
                if (available.isEmpty()) {
                    toast("All your connections are already in this group.");
                    return;
                }
                List<String> ids = new ArrayList<>(available);
                String[] names = new String[ids.size()];
                int[] pending = {ids.size()};
                for (int i = 0; i < ids.size(); i++) {
                    final int position = i;
                    profiles.load(ids.get(i), (uid, name, publicId) -> {
                        names[position] = name;
                        if (--pending[0] == 0 && binding != null) showAddDialog(ids, names);
                    });
                }
            }

            @Override
            public void onFailure(String error) {
                toast(error);
            }
        });
    }

    private void showAddDialog(List<String> ids, String[] names) {
        boolean[] checked = new boolean[ids.size()];
        new AlertDialog.Builder(requireContext()).setTitle("Add connections")
                .setMultiChoiceItems(names, checked, (d, which, yes) -> checked[which] = yes)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Add", (d, which) -> {
                    int count = 0;
                    for (boolean selected : checked) if (selected) count++;
                    if (count == 0) return;
                    for (int i = 0; i < checked.length; i++)
                        if (checked[i]) {
                            groups.setMember(groupId, ids.get(i), true, new GroupRepository.Callback() {
                                @Override
                                public void success() {
                                    // Live listener updates the UI automatically.
                                }

                                @Override
                                public void failure(String error) {
                                    toast(error);
                                }
                            });
                        }
                }).show();
    }

    private void rename() {
        if (group == null) return;
        EditText input = new EditText(requireContext());
        input.setSingleLine(true);
        input.setText(group.name);
        new AlertDialog.Builder(requireContext()).setTitle("Rename group").setView(input)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Save", (d, w) -> groups.rename(groupId,
                        input.getText().toString(), callback("Group renamed."))).show();
    }

    private void delete() {
        if (group == null) return;
        new AlertDialog.Builder(requireContext()).setTitle("Delete " + group.name + "?")
                .setMessage("This removes the group list. Existing shared bills remain in Splits.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (d, w) -> {
                    deleting = true;
                    groups.delete(groupId,
                            new GroupRepository.Callback() {
                                @Override
                                public void success() {
                                    if (binding != null) NavHostFragment.findNavController(
                                            GroupDetailsFragment.this).navigateUp();
                                }

                                @Override
                                public void failure(String error) {
                                    deleting = false;
                                    toast(error);
                                }
                            });
                }).show();
    }

    private void share() {
        if (group == null) return;
        Bundle args = new Bundle();
        args.putStringArrayList("group_member_ids", new ArrayList<>(group.members));
        NavHostFragment.findNavController(this).navigate(
                R.id.action_groupDetailsFragment_to_shareSubscriptionFragment, args);
    }

    private GroupRepository.Callback callback(String message) {
        return new GroupRepository.Callback() {
            @Override
            public void success() {
                toast(message);
            }

            @Override
            public void failure(String error) {
                toast(error);
            }
        };
    }

    private int dp(int value) {
        return (int) (value * getResources().getDisplayMetrics().density);
    }

    private void toast(String message) {
        if (isAdded()) Toast.makeText(requireContext(), message, Toast.LENGTH_SHORT).show();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        stopObservingGroup();
        binding = null;
    }
}
