package com.tfmhntspn.subguard.adapters;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.tfmhntspn.subguard.databinding.ItemConnectionPersonBinding;
import com.tfmhntspn.subguard.models.Connection;
import com.tfmhntspn.subguard.repositories.PublicProfileRepository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class ConnectionPersonAdapter extends RecyclerView.Adapter<ConnectionPersonAdapter.Holder> {

    public interface ActionListener {
        void onAccept(Connection connection);
        void onDecline(Connection connection);
    }

    public interface RemoveListener {
        void onRemove(Connection connection, String displayName);
    }

    private static class Profile {
        final String name;
        final String publicId;
        Profile(String name, String publicId) {
            this.name = name;
            this.publicId = publicId;
        }
    }

    private final List<Connection> all = new ArrayList<>();
    private final List<Connection> shown = new ArrayList<>();
    private final Map<String, Profile> profiles = new HashMap<>();
    private final Set<String> loading = new HashSet<>();
    private final PublicProfileRepository profileRepository = new PublicProfileRepository();
    private final String currentUid;
    private final boolean received;
    private final ActionListener actions;
    private final RemoveListener removeListener;
    private final Runnable onListChanged;
    private String query = "";

    public ConnectionPersonAdapter(String currentUid, boolean received,
                                   ActionListener actions, Runnable onListChanged) {
        this(currentUid, received, actions, null, onListChanged);
    }

    public ConnectionPersonAdapter(String currentUid, boolean received,
                                   ActionListener actions, RemoveListener removeListener,
                                   Runnable onListChanged) {
        this.currentUid = currentUid;
        this.received = received;
        this.actions = actions;
        this.removeListener = removeListener;
        this.onListChanged = onListChanged;
    }

    @NonNull @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(ItemConnectionPersonBinding.inflate(
                LayoutInflater.from(parent.getContext()), parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder holder, int position) {
        Connection connection = shown.get(position);
        Profile profile = profiles.get(otherUid(connection));
        String name = profile == null ? "Loading..." : profile.name;
        holder.binding.tvPersonName.setText(name);
        holder.binding.tvPersonPublicId.setText(profile == null ? "" : profile.publicId);
        holder.binding.tvPersonAvatar.setText(initials(name));
        holder.binding.layoutRequestActions.setVisibility(received ? View.VISIBLE : View.GONE);
        if (received && actions != null) {
            holder.binding.btnAccept.setOnClickListener(v -> actions.onAccept(connection));
            holder.binding.btnDecline.setOnClickListener(v -> actions.onDecline(connection));
        } else {
            holder.binding.btnAccept.setOnClickListener(null);
            holder.binding.btnDecline.setOnClickListener(null);
        }
        boolean showRemove = !received && removeListener != null;
        holder.binding.btnRemove.setVisibility(showRemove ? View.VISIBLE : View.GONE);
        if (showRemove) {
            String displayName = (profile != null && profile.name != null && !profile.name.isEmpty())
                    ? profile.name : "this connection";
            holder.binding.btnRemove.setOnClickListener(v ->
                    removeListener.onRemove(connection, displayName));
        } else {
            holder.binding.btnRemove.setOnClickListener(null);
        }
    }

    @Override public int getItemCount() { return shown.size(); }

    public void setConnections(List<Connection> connections) {
        all.clear();
        all.addAll(connections);
        filter(query);
        for (Connection connection : connections) {
            String uid = otherUid(connection);
            if (!profiles.containsKey(uid) && loading.add(uid)) {
                profileRepository.load(uid, (returnedUid, name, publicId) -> {
                    loading.remove(returnedUid);
                    profiles.put(returnedUid, new Profile(name, publicId));
                    filter(query);
                });
            }
        }
    }

    public void filter(String text) {
        query = text == null ? "" : text.trim().toLowerCase(Locale.ROOT);
        shown.clear();
        for (Connection connection : all) {
            Profile profile = profiles.get(otherUid(connection));
            String name = profile == null ? "" : profile.name;
            String id = profile == null ? "" : profile.publicId;
            if (query.isEmpty()
                    || name.toLowerCase(Locale.ROOT).contains(query)
                    || id.toLowerCase(Locale.ROOT).contains(query)) {
                shown.add(connection);
            }
        }
        notifyDataSetChanged();
        if (onListChanged != null) onListChanged.run();
    }

    private String otherUid(Connection connection) {
        if (received) return connection.getSenderId();
        return currentUid.equals(connection.getSenderId())
                ? connection.getReceiverId() : connection.getSenderId();
    }

    private String initials(String name) {
        if (name == null || name.isEmpty() || name.equals("Loading...")
                || name.equals("Unknown User")) return "?";
        String[] words = name.trim().split("\\s+");
        if (words[0].isEmpty()) return "?";
        String result = words[0].substring(0, 1).toUpperCase(Locale.ROOT);
        if (words.length > 1) result += words[words.length - 1]
                .substring(0, 1).toUpperCase(Locale.ROOT);
        return result;
    }

    static class Holder extends RecyclerView.ViewHolder {
        final ItemConnectionPersonBinding binding;
        Holder(ItemConnectionPersonBinding binding) {
            super(binding.getRoot());
            this.binding = binding;
        }
    }
}
