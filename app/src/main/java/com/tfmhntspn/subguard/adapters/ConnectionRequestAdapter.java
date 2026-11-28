package com.tfmhntspn.subguard.adapters;

import android.view.LayoutInflater;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.tfmhntspn.subguard.databinding.ItemConnectionRequestBinding;
import com.tfmhntspn.subguard.models.Connection;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Locale;

public class ConnectionRequestAdapter
        extends RecyclerView.Adapter<ConnectionRequestAdapter.ViewHolder> {

    public interface OnCancelClickListener {
        void onCancelClick(Connection connection);
    }

    private final List<Connection> requests = new ArrayList<>();
    private final List<Connection> allRequests = new ArrayList<>();
    private String filter = "";
    private final Map<String, String> displayNames;
    private final Map<String, String> publicIds = new java.util.HashMap<>();
    private final OnCancelClickListener cancelListener;

    public ConnectionRequestAdapter(
            Map<String, String> displayNames,
            OnCancelClickListener cancelListener) {

        this.displayNames = displayNames;
        this.cancelListener = cancelListener;
    }

    @NonNull
    @Override
    public ViewHolder onCreateViewHolder(
            @NonNull ViewGroup parent, int viewType) {

        ItemConnectionRequestBinding binding =
                ItemConnectionRequestBinding.inflate(
                        LayoutInflater.from(parent.getContext()),
                        parent,
                        false
                );

        return new ViewHolder(binding);
    }

    @Override
    public void onBindViewHolder(
            @NonNull ViewHolder holder, int position) {

        Connection connection = requests.get(position);

        // Look up the recipient's display name
        String name = displayNames.get(connection.getReceiverId());

        if (name == null || name.trim().isEmpty()) {
            name = "Unknown User";
        }

        holder.binding.tvConnectionName.setText(name);
        holder.binding.tvConnectionStatus.setText(
                connection.getStatus()
        );

        // Generate avatar initials
        String initials = getInitials(name);
        holder.binding.tvConnectionAvatar.setText(initials);

        // Pass the selected connection to the fragment
        holder.binding.btnCancelConnection.setOnClickListener(v ->
                cancelListener.onCancelClick(connection)
        );
    }

    @Override
    public int getItemCount() {
        return requests.size();
    }

    public void updateRequests(List<Connection> newRequests) {
        allRequests.clear();
        allRequests.addAll(newRequests);
        applyFilter();
    }

    public void filter(String text) {
        filter = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        applyFilter();
    }

    private void applyFilter() {
        requests.clear();
        for (Connection connection : allRequests) {
            String name = displayNames.get(connection.getReceiverId());
            if (filter.isEmpty() || (name != null && name.toLowerCase(Locale.ROOT).contains(filter))
                    || (publicIds.containsKey(connection.getReceiverId())
                    && publicIds.get(connection.getReceiverId()).toLowerCase(Locale.ROOT).contains(filter))
                    || connection.getReceiverId().toLowerCase(Locale.ROOT).contains(filter)) {
                requests.add(connection);
            }
        }
        notifyDataSetChanged();
    }

    public void updateDisplayName(String uid, String name) {

        if (uid == null || name == null) {
            return;
        }

        displayNames.put(uid, name);
        applyFilter();
    }

    public void updateProfile(String uid, String name, String publicId) {
        if (uid == null) return;
        displayNames.put(uid, name == null ? "Unknown User" : name);
        publicIds.put(uid, publicId == null ? "" : publicId);
        applyFilter();
    }

    private String getInitials(String name) {
        String[] parts = name.trim().split("\\s+");

        if (parts.length == 0 || parts[0].isEmpty()) {
            return "?";
        }

        String initials = parts[0].substring(0, 1).toUpperCase();

        if (parts.length > 1) {
            initials += parts[parts.length - 1]
                    .substring(0, 1).toUpperCase();
        }

        return initials;
    }

    public static class ViewHolder extends RecyclerView.ViewHolder {

        final ItemConnectionRequestBinding binding;

        public ViewHolder(ItemConnectionRequestBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
