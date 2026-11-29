package com.tfmhntspn.subguard.fragments;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.navigation.fragment.NavHostFragment;
import androidx.recyclerview.widget.LinearLayoutManager;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.firebase.database.DataSnapshot;
import com.google.firebase.database.DatabaseError;
import com.google.firebase.database.DatabaseReference;
import com.google.firebase.database.FirebaseDatabase;
import com.google.firebase.database.ValueEventListener;

import com.tfmhntspn.subguard.R;
import com.tfmhntspn.subguard.databinding.FragmentAddRoommateBinding;
import com.tfmhntspn.subguard.adapters.ConnectionRequestAdapter;
import com.tfmhntspn.subguard.adapters.ConnectionPersonAdapter;
import com.tfmhntspn.subguard.repositories.ConnectionRepository;
import com.tfmhntspn.subguard.models.Connection;
import com.tfmhntspn.subguard.repositories.PublicProfileRepository;
import com.tfmhntspn.subguard.repositories.UserRepository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.List;

public class AddRoommateFragment extends Fragment {

    private FragmentAddRoommateBinding binding;
    private ConnectionRequestAdapter requestAdapter;
    private ConnectionRepository connectionRepository;
    private UserRepository userRepository;
    private ConnectionPersonAdapter connectedAdapter;
    private ConnectionPersonAdapter receivedAdapter;
    private String selectedTab = "connected";

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
                             @Nullable Bundle savedInstanceState) {
        binding = FragmentAddRoommateBinding.inflate(inflater, container, false);
        return binding.getRoot();
    }

    @Override
    public void onViewCreated(@NonNull View view, @Nullable Bundle savedInstanceState) {
        super.onViewCreated(view, savedInstanceState);

        connectionRepository = new ConnectionRepository();
        userRepository = new UserRepository();

        FirebaseUser signedInUser = FirebaseAuth.getInstance().getCurrentUser();
        String myUid = signedInUser == null ? "" : signedInUser.getUid();
        connectedAdapter = new ConnectionPersonAdapter(myUid, false, null,
                this::confirmRemoveConnection, this::updateConnectionEmptyStates);
        receivedAdapter = new ConnectionPersonAdapter(myUid, true,
                new ConnectionPersonAdapter.ActionListener() {
                    @Override
                    public void onAccept(Connection connection) {
                        respondToRequest(connection, true);
                    }

                    @Override
                    public void onDecline(Connection connection) {
                        respondToRequest(connection, false);
                    }
                }, this::updateConnectionEmptyStates);

        binding.rvConnectedUsers.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvConnectedUsers.setAdapter(connectedAdapter);
        binding.rvConnectedUsers.setNestedScrollingEnabled(false);
        binding.rvReceivedRequests.setLayoutManager(new LinearLayoutManager(requireContext()));
        binding.rvReceivedRequests.setAdapter(receivedAdapter);
        binding.rvReceivedRequests.setNestedScrollingEnabled(false);

        binding.btnConnectedTab.setOnClickListener(v -> switchTab("connected"));

        binding.btnReceivedTab.setOnClickListener(v -> switchTab("received"));

        binding.btnSentTab.setOnClickListener(v -> switchTab("sent"));

        binding.rvSentRequests.setLayoutManager(
                new LinearLayoutManager(requireContext())
        );


        requestAdapter = new ConnectionRequestAdapter(
                new HashMap<>(),
                connection -> {

                    FirebaseUser currentUser =
                            FirebaseAuth.getInstance().getCurrentUser();

                    if (currentUser == null) {
                        Toast.makeText(
                                requireContext(),
                                "Please sign in first.",
                                Toast.LENGTH_SHORT
                        ).show();
                        return;
                    }

                    connectionRepository.cancelConnectionRequest(
                            connection.getConnectionId(),
                            currentUser.getUid(),
                            new ConnectionRepository.RequestCallback() {

                                @Override
                                public void onSuccess(String requestId) {

                                    if (binding == null || !isAdded()) return;

                                    Toast.makeText(
                                            requireContext(),
                                            "Connection request cancelled.",
                                            Toast.LENGTH_SHORT
                                    ).show();

                                    loadSentRequests(
                                            requestAdapter,
                                            connectionRepository
                                    );
                                }

                                @Override
                                public void onFailure(String error) {

                                    if (binding == null || !isAdded())
                                        return;

                                    Toast.makeText(
                                            requireContext(),
                                            "Unable to cancel request: " + error,
                                            Toast.LENGTH_LONG
                                    ).show();
                                }
                            }
                    );
                }
        );


        binding.rvSentRequests.setAdapter(requestAdapter);
        updateEmptyState(requestAdapter);

        loadYourPublicId();

        loadSentRequests(requestAdapter, connectionRepository);

        binding.etSearchConnections.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                String search = s.toString();
                connectedAdapter.filter(search);
                receivedAdapter.filter(search);
                requestAdapter.filter(search);
                updateConnectionEmptyStates();
                updateEmptyState(requestAdapter);
            }

            @Override
            public void afterTextChanged(Editable s) {
            }
        });

        switchTab("connected");


        binding.btnBack.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigateUp());


        binding.btnSendRequest.setOnClickListener(v -> {

            String id = binding.etConnectionId.getText() != null
                    ? binding.etConnectionId.getText()
                    .toString()
                    .trim()
                    .toUpperCase(Locale.ROOT)
                    : "";

            // Check for empty input
            if (id.isEmpty()) {
                binding.etConnectionId.setError(
                        "Please enter a SubscriptionGuard ID"
                );
                return;
            }

            // Validate ID format
            if (!id.matches("SG-[A-Z0-9]{6}")) {
                binding.etConnectionId.setError(
                        "Use the format SG-XXXXXX"
                );
                return;
            }

            binding.etConnectionId.setError(null);

            FirebaseUser currentUser =
                    FirebaseAuth.getInstance().getCurrentUser();

            if (currentUser == null) {
                Toast.makeText(
                        requireContext(),
                        "Please sign in first.",
                        Toast.LENGTH_SHORT
                ).show();
                return;
            }

            // Look up the public ID in Firebase
            DatabaseReference lookupRef =
                    FirebaseDatabase.getInstance()
                            .getReference("publicIds")
                            .child(id);

            binding.btnSendRequest.setEnabled(false);

            lookupRef.addListenerForSingleValueEvent(
                    new ValueEventListener() {

                        @Override
                        public void onDataChange(
                                @NonNull DataSnapshot snapshot) {

                            if (binding == null) return;

                            binding.btnSendRequest.setEnabled(true);

                            String targetUid =
                                    snapshot.getValue(String.class);

                            // No user has this public ID
                            if (targetUid == null) {

                                binding.etConnectionId.setError(
                                        "No user found with this ID"
                                );
                                return;
                            }

                            // Prevent connecting with yourself
                            if (targetUid.equals(currentUser.getUid())) {

                                binding.etConnectionId.setError(
                                        "You cannot connect with yourself"
                                );
                                return;
                            }


                            // User exists: send a real connection request
                            binding.btnSendRequest.setEnabled(false);

                            connectionRepository.sendConnectionRequest(
                                    currentUser.getUid(),
                                    targetUid,
                                    new ConnectionRepository.RequestCallback() {

                                        @Override
                                        public void onSuccess(String requestId) {

                                            if (binding == null || !isAdded()) return;

                                            binding.btnSendRequest.setEnabled(true);

                                            Toast.makeText(
                                                    requireContext(),
                                                    "Connection request sent!",
                                                    Toast.LENGTH_SHORT
                                            ).show();

                                            // Clear input after successful saving
                                            binding.etConnectionId.setText("");
                                            loadSentRequests(requestAdapter, connectionRepository);
                                        }

                                        @Override
                                        public void onFailure(String error) {

                                            if (binding == null || !isAdded()) return;

                                            binding.btnSendRequest.setEnabled(true);

                                            Toast.makeText(
                                                    requireContext(),
                                                    "Could not send request: " + error,
                                                    Toast.LENGTH_LONG
                                            ).show();
                                        }
                                    }
                            );

                        }

                        @Override
                        public void onCancelled(
                                @NonNull DatabaseError error) {

                            if (binding == null) return;

                            binding.btnSendRequest.setEnabled(true);

                            Toast.makeText(
                                    requireContext(),
                                    "Lookup failed: " + error.getMessage(),
                                    Toast.LENGTH_LONG
                            ).show();
                        }
                    }
            );
        });

    }

    private void updateEmptyState(ConnectionRequestAdapter adapter) {

        boolean isEmpty = adapter.getItemCount() == 0;

        binding.tvNoSentRequests.setVisibility(
                isEmpty ? View.VISIBLE : View.GONE
        );

        binding.rvSentRequests.setVisibility(
                isEmpty ? View.GONE : View.VISIBLE
        );
    }


    private void loadSentRequests(
            ConnectionRequestAdapter adapter,
            ConnectionRepository repository
    ) {

        FirebaseUser user =
                FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) {
            adapter.updateRequests(new ArrayList<>());
            updateEmptyState(adapter);
            return;
        }

        repository.getSentRequests(
                user.getUid(),
                new ConnectionRepository.LoadRequestsCallback() {

                    @Override
                    public void onSuccess(List<Connection> requests) {

                        if (binding == null || !isAdded()) return;

                        adapter.updateRequests(requests);
                        updateEmptyState(adapter);
                        PublicProfileRepository profileRepository =
                                new PublicProfileRepository();

                        for (Connection connection : requests) {

                            String otherUid = connection.getReceiverId();

                            profileRepository.load(
                                    otherUid,
                                    (uid, name, publicId) -> {

                                        if (binding == null || !isAdded()) {
                                            return;
                                        }

                                        adapter.updateProfile(uid, name, publicId);
                                    }
                            );
                        }
                    }

                    @Override
                    public void onFailure(String error) {

                        if (binding == null || !isAdded()) return;

                        Toast.makeText(
                                requireContext(),
                                "Unable to load sent requests: " + error,
                                Toast.LENGTH_LONG
                        ).show();
                    }
                }
        );
    }


    private void loadYourPublicId() {

        FirebaseUser user =
                FirebaseAuth.getInstance().getCurrentUser();

        if (user == null) {
            binding.tvYourId.setText("Not signed in");
            binding.btnCopyId.setEnabled(false);
            binding.btnShareId.setEnabled(false);
            return;
        }

        binding.tvYourId.setText("Loading...");
        binding.btnCopyId.setEnabled(false);
        binding.btnShareId.setEnabled(false);

        userRepository.ensurePublicId(
                user,
                new UserRepository.PublicIdCallback() {

                    @Override
                    public void onSuccess(String publicId) {

                        if (binding == null) return;

                        if (publicId == null || publicId.isEmpty()) {
                            binding.tvYourId.setText("ID unavailable");
                            return;
                        }

                        binding.tvYourId.setText(publicId);

                        binding.btnCopyId.setEnabled(true);
                        binding.btnShareId.setEnabled(true);

                        // Copy ID
                        binding.btnCopyId.setOnClickListener(v -> {

                            ClipboardManager clipboard =
                                    (ClipboardManager) requireContext()
                                            .getSystemService(
                                                    Context.CLIPBOARD_SERVICE
                                            );

                            if (clipboard == null) return;

                            clipboard.setPrimaryClip(
                                    ClipData.newPlainText(
                                            "SubscriptionGuard ID",
                                            publicId
                                    )
                            );

                            Toast.makeText(
                                    requireContext(),
                                    "Connection ID copied",
                                    Toast.LENGTH_SHORT
                            ).show();
                        });

                        // Share ID
                        binding.btnShareId.setOnClickListener(v -> {

                            Intent intent = new Intent(Intent.ACTION_SEND);

                            intent.setType("text/plain");

                            intent.putExtra(
                                    Intent.EXTRA_TEXT,
                                    "Connect with me on SubscriptionGuard! "
                                            + "My ID is " + publicId
                            );

                            startActivity(
                                    Intent.createChooser(
                                            intent,
                                            "Share Connection ID"
                                    )
                            );
                        });
                    }

                    @Override
                    public void onFailure(String error) {

                        if (binding == null) return;

                        binding.tvYourId.setText("Unable to load ID");
                        binding.btnCopyId.setEnabled(false);
                        binding.btnShareId.setEnabled(false);
                        showError("Unable to load Connection ID: " + error);
                    }
                }
        );
    }

    private void switchTab(String selectedTab) {

        if (binding == null) return;

        this.selectedTab = selectedTab;
        if (connectedAdapter != null && receivedAdapter != null && requestAdapter != null) {
            if ("connected".equals(selectedTab)) loadConnected();
            else if ("received".equals(selectedTab)) loadReceived();
            else loadSentRequests(requestAdapter, connectionRepository);
        }

        boolean connected = selectedTab.equals("connected");
        boolean received = selectedTab.equals("received");
        boolean sent = selectedTab.equals("sent");

        // Show the selected content
        binding.layoutConnectedTab.setVisibility(
                connected ? View.VISIBLE : View.GONE);

        binding.layoutReceivedTab.setVisibility(
                received ? View.VISIBLE : View.GONE);

        binding.layoutSentTab.setVisibility(
                sent ? View.VISIBLE : View.GONE);

        // Selected tab background
        binding.btnConnectedTab.setBackgroundResource(
                connected ? R.drawable.bg_pill_green
                        : R.drawable.bg_pill_elevated);

        binding.btnReceivedTab.setBackgroundResource(
                received ? R.drawable.bg_pill_green
                        : R.drawable.bg_pill_elevated);

        binding.btnSentTab.setBackgroundResource(
                sent ? R.drawable.bg_pill_green
                        : R.drawable.bg_pill_elevated);

        // Selected tab text
        int selectedColor = androidx.core.content.ContextCompat.getColor(
                requireContext(), R.color.accent_green_text);

        int normalColor = androidx.core.content.ContextCompat.getColor(
                requireContext(), R.color.text_secondary);

        binding.btnConnectedTab.setTextColor(
                connected ? selectedColor : normalColor);

        binding.btnReceivedTab.setTextColor(
                received ? selectedColor : normalColor);

        binding.btnSentTab.setTextColor(
                sent ? selectedColor : normalColor);

        // Update search hint
        binding.etSearchConnections.setHint(
                connected ? "Search connections..."
                        : received ? "Search received requests..."
                          : "Search sent requests...");
    }

    private void loadConnected() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;
        connectionRepository.getAcceptedConnections(user.getUid(),
                new ConnectionRepository.LoadRequestsCallback() {
                    @Override
                    public void onSuccess(List<Connection> connections) {
                        if (binding == null || !isAdded()) return;
                        connectedAdapter.setConnections(connections);
                    }

                    @Override
                    public void onFailure(String error) {
                        showError("Unable to load connections: " + error);
                    }
                });
    }

    private void loadReceived() {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;
        connectionRepository.getReceivedRequests(user.getUid(),
                new ConnectionRepository.LoadRequestsCallback() {
                    @Override
                    public void onSuccess(List<Connection> requests) {
                        if (binding == null || !isAdded()) return;
                        receivedAdapter.setConnections(requests);
                    }

                    @Override
                    public void onFailure(String error) {
                        showError("Unable to load received requests: " + error);
                    }
                });
    }

    private void respondToRequest(Connection connection, boolean accept) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) return;
        ConnectionRepository.RequestCallback callback = new ConnectionRepository.RequestCallback() {
            @Override
            public void onSuccess(String requestId) {
                if (binding == null || !isAdded()) return;
                Toast.makeText(requireContext(), accept ? "Connection accepted" : "Request declined",
                        Toast.LENGTH_SHORT).show();
                loadReceived();
                loadConnected();
            }

            @Override
            public void onFailure(String error) {
                showError("Unable to update request: " + error);
            }
        };
        if (accept) connectionRepository.acceptConnectionRequest(connection.getConnectionId(),
                user.getUid(), callback);
        else connectionRepository.declineConnectionRequest(connection.getConnectionId(),
                user.getUid(), callback);
    }

    private void confirmRemoveConnection(Connection connection, String displayName) {
        if (!isAdded()) return;
        new AlertDialog.Builder(requireContext())
                .setTitle("Remove connection?")
                .setMessage("Remove " + displayName
                        + " from your connections? Existing shared bills will remain in Splits.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Remove", (dialog, which) -> removeConnection(connection))
                .show();
    }

    private void removeConnection(Connection connection) {
        FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
        if (user == null) {
            showError("Please sign in first.");
            return;
        }
        connectionRepository.removeConnection(
                connection.getConnectionId(),
                user.getUid(),
                new ConnectionRepository.RequestCallback() {
                    @Override
                    public void onSuccess(String requestId) {
                        if (binding == null || !isAdded()) return;
                        Toast.makeText(
                                requireContext(),
                                "Connection removed",
                                Toast.LENGTH_SHORT
                        ).show();
                        loadConnected();
                    }

                    @Override
                    public void onFailure(String error) {
                        showError("Unable to remove connection: " + error);
                    }
                }
        );
    }

    private void updateConnectionEmptyStates() {
        if (binding == null || connectedAdapter == null || receivedAdapter == null) return;
        boolean connectedEmpty = connectedAdapter.getItemCount() == 0;
        binding.tvNoConnections.setVisibility(connectedEmpty ? View.VISIBLE : View.GONE);
        binding.rvConnectedUsers.setVisibility(connectedEmpty ? View.GONE : View.VISIBLE);
        boolean receivedEmpty = receivedAdapter.getItemCount() == 0;
        binding.tvNoReceivedRequests.setVisibility(receivedEmpty ? View.VISIBLE : View.GONE);
        binding.rvReceivedRequests.setVisibility(receivedEmpty ? View.GONE : View.VISIBLE);
    }

    private void showError(String error) {
        if (binding != null && isAdded()) {
            Toast.makeText(requireContext(), error, Toast.LENGTH_LONG).show();
        }
    }

    @Override
    public void onResume() {
        super.onResume();
        if (binding != null && connectedAdapter != null && receivedAdapter != null) {
            loadConnected();
            loadReceived();
            if (requestAdapter != null) loadSentRequests(requestAdapter, connectionRepository);
        }
    }


    @Override
    public void onDestroyView() {
        super.onDestroyView();
        binding = null;
    }
}
