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
import androidx.core.content.ContextCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;

import com.tfmhntspn.subguard.R;
import com.tfmhntspn.subguard.databinding.FragmentManageGroupsBinding;
import com.tfmhntspn.subguard.models.Connection;
import com.tfmhntspn.subguard.repositories.ConnectionRepository;
import com.tfmhntspn.subguard.repositories.GroupRepository;
import com.tfmhntspn.subguard.repositories.PublicProfileRepository;

import java.util.ArrayList;
import java.util.List;

public class ManageGroupsFragment extends Fragment {

    private FragmentManageGroupsBinding binding;

    private final GroupRepository groupRepository =
            new GroupRepository();

    private final ConnectionRepository connectionRepository =
            new ConnectionRepository();

    private final PublicProfileRepository profileRepository =
            new PublicProfileRepository();

    private GroupRepository.ListenerHandle groupsHandle;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {

        binding = FragmentManageGroupsBinding.inflate(
                inflater,
                container,
                false
        );

        return binding.getRoot();
    }

    @Override
    public void onViewCreated(
            @NonNull View view,
            @Nullable Bundle savedInstanceState) {

        super.onViewCreated(view, savedInstanceState);

        binding.btnBack.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigateUp());

        binding.btnCreateGroup.setOnClickListener(v ->
                showCreateGroupDialog());
    }

    @Override
    public void onStart() {
        super.onStart();
        startObservingGroups();
    }

    @Override
    public void onStop() {
        super.onStop();
        stopObservingGroups();
    }

    private void startObservingGroups() {
        stopObservingGroups();
        if (binding == null) return;

        binding.tvNoGroups.setText("Loading groups...");
        binding.tvNoGroups.setVisibility(View.VISIBLE);

        groupsHandle = groupRepository.observeList(new GroupRepository.LoadCallback() {

            @Override
            public void loaded(List<GroupRepository.Group> groups) {

                if (binding == null) return;

                binding.layoutGroups.removeAllViews();

                if (groups.isEmpty()) {

                    binding.tvNoGroups.setText(
                            "No groups yet. Create one to get started.");

                    binding.tvNoGroups.setVisibility(View.VISIBLE);

                    return;
                }

                binding.tvNoGroups.setVisibility(View.GONE);

                for (GroupRepository.Group group : groups) {
                    addGroupCard(group);
                }
            }

            @Override
            public void failed(String error) {

                if (binding == null) return;

                binding.tvNoGroups.setVisibility(View.VISIBLE);
                binding.tvNoGroups.setText(
                        "Unable to load groups: " + error);
            }
        });
    }

    private void stopObservingGroups() {
        if (groupsHandle != null) {
            groupsHandle.remove();
            groupsHandle = null;
        }
    }

    private void addGroupCard(GroupRepository.Group group) {

        LinearLayout card = new LinearLayout(requireContext());

        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_card_rounded);

        int padding = dp(16);

        card.setPadding(padding, padding, padding, padding);

        LinearLayout.LayoutParams params =
                new LinearLayout.LayoutParams(
                        LinearLayout.LayoutParams.MATCH_PARENT,
                        LinearLayout.LayoutParams.WRAP_CONTENT);

        params.bottomMargin = dp(10);

        card.setLayoutParams(params);

        TextView name = new TextView(requireContext());

        name.setText(group.name);
        name.setTextSize(16);
        name.setTypeface(
                null,
                android.graphics.Typeface.BOLD);

        name.setTextColor(ContextCompat.getColor(
                requireContext(),
                R.color.text_primary));

        card.addView(name);

        TextView details = new TextView(requireContext());

        int memberCount = group.members.size();

        details.setText(
                memberCount + (memberCount == 1
                        ? " member"
                        : " members"));

        details.setTextSize(13);

        details.setTextColor(ContextCompat.getColor(
                requireContext(),
                R.color.text_secondary));

        details.setPadding(0, dp(6), 0, 0);

        card.addView(details);

        card.setClickable(true);
        card.setFocusable(true);

        card.setOnClickListener(v -> {
            Bundle args = new Bundle();
            args.putString("group_id", group.id);
            NavHostFragment.findNavController(this).navigate(
                    R.id.action_householdSettingsFragment_to_groupDetailsFragment, args);
        });

        binding.layoutGroups.addView(card);
    }

    private void showCreateGroupDialog() {

        EditText nameInput = new EditText(requireContext());

        nameInput.setHint("Group name");
        nameInput.setSingleLine(true);

        int padding = dp(16);

        nameInput.setPadding(
                padding,
                padding,
                padding,
                padding);

        new AlertDialog.Builder(requireContext())
                .setTitle("Create Group")
                .setMessage("Enter a name for your group.")
                .setView(nameInput)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Next", (dialog, which) -> {

                    String groupName = nameInput.getText()
                            .toString()
                            .trim();

                    if (groupName.isEmpty()
                            || groupName.length() > 60) {

                        toast("Enter a group name (1–60 characters).");
                        return;
                    }

                    selectGroupMembers(groupName);
                })
                .show();
    }

    private void selectGroupMembers(String groupName) {

        FirebaseUser user =
                FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) {
            toast("Please sign in.");
            return;
        }

        String myUid = user.getUid();

        connectionRepository.getAcceptedConnections(
                myUid,
                new ConnectionRepository.LoadRequestsCallback() {

                    @Override
                    public void onSuccess(List<Connection> connections) {

                        if (!isAdded() || binding == null) return;

                        List<String> memberIds = new ArrayList<>();

                        for (Connection connection : connections) {

                            String otherUid = myUid.equals(
                                    connection.getSenderId())
                                    ? connection.getReceiverId()
                                    : connection.getSenderId();

                            if (otherUid != null
                                    && !otherUid.equals(myUid)
                                    && !memberIds.contains(otherUid)) {

                                memberIds.add(otherUid);
                            }
                        }

                        if (memberIds.isEmpty()) {

                            new AlertDialog.Builder(requireContext())
                                    .setTitle("No Connections")
                                    .setMessage(
                                            "You don't have any accepted "
                                                    + "connections yet. Create "
                                                    + "an empty group?")
                                    .setNegativeButton("Cancel", null)
                                    .setPositiveButton("Create",
                                            (dialog, which) ->
                                                    createGroup(
                                                            groupName,
                                                            new ArrayList<>()))
                                    .show();

                            return;
                        }

                        loadMemberNames(groupName, memberIds);
                    }

                    @Override
                    public void onFailure(String error) {
                        toast("Unable to load connections: " + error);
                    }
                });
    }

    private void loadMemberNames(
            String groupName,
            List<String> memberIds) {

        String[] names = new String[memberIds.size()];

        int[] remaining = {memberIds.size()};

        for (int i = 0; i < memberIds.size(); i++) {

            final int index = i;

            profileRepository.load(
                    memberIds.get(i),
                    (uid, name, publicId) -> {

                        names[index] = name;

                        remaining[0]--;

                        if (remaining[0] == 0
                                && isAdded()
                                && binding != null) {

                            showMemberSelection(
                                    groupName,
                                    memberIds,
                                    names);
                        }
                    });
        }
    }

    private void showMemberSelection(
            String groupName,
            List<String> memberIds,
            String[] names) {

        boolean[] checked = new boolean[names.length];

        new AlertDialog.Builder(requireContext())
                .setTitle("Select Group Members")
                .setMultiChoiceItems(
                        names,
                        checked,
                        (dialog, position, isChecked) ->
                                checked[position] = isChecked)
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Create Group", (dialog, which) -> {

                    List<String> selectedIds = new ArrayList<>();

                    for (int i = 0; i < checked.length; i++) {

                        if (checked[i]) {
                            selectedIds.add(memberIds.get(i));
                        }
                    }

                    createGroup(groupName, selectedIds);
                })
                .show();
    }

    private void createGroup(
            String groupName,
            List<String> memberIds) {

        groupRepository.create(
                groupName,
                memberIds,
                new GroupRepository.Callback() {

                    @Override
                    public void success() {

                        if (binding == null || !isAdded()) return;

                        toast("Group created successfully!");
                    }

                    @Override
                    public void failure(String error) {
                        toast("Unable to create group: " + error);
                    }
                });
    }

    private void showGroupOptions(GroupRepository.Group group) {

        String[] options = {
                "View Members",
                "Delete Group"
        };

        new AlertDialog.Builder(requireContext())
                .setTitle(group.name)
                .setItems(options, (dialog, which) -> {

                    if (which == 0) {
                        showGroupMembers(group);
                    } else {
                        confirmDeleteGroup(group);
                    }
                })
                .show();
    }

    private void showGroupMembers(GroupRepository.Group group) {

        if (group.members.isEmpty()) {

            new AlertDialog.Builder(requireContext())
                    .setTitle(group.name)
                    .setMessage("This group has no members.")
                    .setPositiveButton("OK", null)
                    .show();

            return;
        }

        String[] names = new String[group.members.size()];

        int[] remaining = {group.members.size()};

        for (int i = 0; i < group.members.size(); i++) {

            final int index = i;

            profileRepository.load(
                    group.members.get(i),
                    (uid, name, publicId) -> {

                        names[index] = name;

                        remaining[0]--;

                        if (remaining[0] == 0 && isAdded()) {

                            StringBuilder message =
                                    new StringBuilder();

                            for (String memberName : names) {

                                message.append("• ")
                                        .append(memberName)
                                        .append("\n");
                            }

                            new AlertDialog.Builder(requireContext())
                                    .setTitle(group.name + " Members")
                                    .setMessage(message.toString())
                                    .setPositiveButton("Close", null)
                                    .show();
                        }
                    });
        }
    }

    private void confirmDeleteGroup(GroupRepository.Group group) {

        new AlertDialog.Builder(requireContext())
                .setTitle("Delete Group?")
                .setMessage(
                        "Are you sure you want to delete "
                                + group.name + "?")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", (dialog, which) -> {

                    groupRepository.delete(
                            group.id,
                            new GroupRepository.Callback() {

                                @Override
                                public void success() {

                                    if (binding == null || !isAdded()) return;

                                    toast("Group deleted.");
                                }

                                @Override
                                public void failure(String error) {

                                    toast("Unable to delete group: " + error);
                                }
                            });
                })
                .show();
    }

    private int dp(int value) {

        return (int) (
                value * getResources()
                        .getDisplayMetrics().density);
    }

    private void toast(String message) {

        if (isAdded()) {

            Toast.makeText(
                    requireContext(),
                    message,
                    Toast.LENGTH_SHORT
            ).show();
        }
    }

    @Override
    public void onDestroyView() {

        super.onDestroyView();
        stopObservingGroups();
        binding = null;
    }
}
