package com.tfmhntspn.subguard;

import android.os.Bundle;
import android.view.View;

import androidx.activity.EdgeToEdge;
import androidx.appcompat.app.AppCompatActivity;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;
import androidx.navigation.NavController;
import androidx.navigation.NavDestination;
import androidx.navigation.NavOptions;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.NavigationUI;

import com.google.firebase.auth.FirebaseAuth;
import com.tfmhntspn.subguard.databinding.ActivityMainBinding;
import com.tfmhntspn.subguard.utils.SessionManager;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

public class MainActivity extends AppCompatActivity {

    private static final Set<Integer> AUTH_DESTINATIONS = new HashSet<>(Arrays.asList(
            R.id.welcomeFragment,
            R.id.loginFragment,
            R.id.signUpFragment,
            R.id.forgotPasswordFragment
    ));

    private ActivityMainBinding binding;
    private NavController navController;
    private FirebaseAuth.AuthStateListener authStateListener;
    private boolean isTopLevelDestination = false;
    private boolean isImeVisible = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        EdgeToEdge.enable(this);
        binding = ActivityMainBinding.inflate(getLayoutInflater());
        setContentView(binding.getRoot());

        // Prevent BottomNavigationView's built-in inset handler from double-padding the bottom bar
        ViewCompat.setOnApplyWindowInsetsListener(binding.bottomNav, (v, insets) -> insets);

        NavHostFragment navHostFragment = (NavHostFragment) getSupportFragmentManager()
                .findFragmentById(R.id.nav_host_fragment);
        if (navHostFragment != null) {
            navController = navHostFragment.getNavController();
            NavigationUI.setupWithNavController(binding.bottomNav, navController);

            Set<Integer> topLevelDestinations = new HashSet<>(Arrays.asList(
                    R.id.homeFragment,
                    R.id.subscriptionsFragment,
                    R.id.splitsFragment,
                    R.id.profileFragment
            ));

            navController.addOnDestinationChangedListener((controller, destination, arguments) -> {
                isTopLevelDestination = topLevelDestinations.contains(destination.getId());
                updateBottomNavVisibility();
                ViewCompat.requestApplyInsets(binding.main);
            });

            if (savedInstanceState == null
                    && SessionManager.isSignedIn()
                    && navController.getCurrentDestination() != null
                    && navController.getCurrentDestination().getId() == R.id.welcomeFragment) {
                navController.navigate(R.id.action_welcomeFragment_to_homeFragment);
            }
        }

        authStateListener = firebaseAuth -> {
            if (firebaseAuth.getCurrentUser() == null && isOnProtectedDestination()) {
                SessionManager.clearLocalSession(this);
                redirectToWelcome();
            }
        };

        ViewCompat.setOnApplyWindowInsetsListener(binding.main, (v, insets) -> {
            Insets systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars());
            Insets ime = insets.getInsets(WindowInsetsCompat.Type.ime());
            isImeVisible = insets.isVisible(WindowInsetsCompat.Type.ime());

            updateBottomNavVisibility();

            boolean showBottomNav = isTopLevelDestination && !isImeVisible;
            if (showBottomNav) {
                v.setPadding(systemBars.left, systemBars.top, systemBars.right, 0);
                binding.bottomNav.setPadding(0, 0, 0, systemBars.bottom);
            } else {
                int bottomInset = Math.max(systemBars.bottom, ime.bottom);
                v.setPadding(systemBars.left, systemBars.top, systemBars.right, bottomInset);
                binding.bottomNav.setPadding(0, 0, 0, 0);
            }
            return WindowInsetsCompat.CONSUMED;
        });
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (authStateListener != null) {
            FirebaseAuth.getInstance().addAuthStateListener(authStateListener);
        }
        if (SessionManager.isSignedIn()) {
            SessionManager.validateSession(this, () -> runOnUiThread(this::redirectToWelcome));
        } else if (isOnProtectedDestination()) {
            redirectToWelcome();
        }
    }

    @Override
    protected void onStop() {
        if (authStateListener != null) {
            FirebaseAuth.getInstance().removeAuthStateListener(authStateListener);
        }
        super.onStop();
    }

    private boolean isOnProtectedDestination() {
        if (navController == null) return false;
        NavDestination current = navController.getCurrentDestination();
        return current != null && !AUTH_DESTINATIONS.contains(current.getId());
    }

    private void redirectToWelcome() {
        if (isFinishing() || isDestroyed() || navController == null) return;
        NavDestination current = navController.getCurrentDestination();
        if (current != null && current.getId() == R.id.welcomeFragment) return;

        NavOptions options = new NavOptions.Builder()
                .setPopUpTo(R.id.nav_graph, true)
                .build();
        navController.navigate(R.id.welcomeFragment, null, options);
    }

    private void updateBottomNavVisibility() {
        boolean showBottomNav = isTopLevelDestination && !isImeVisible;
        binding.bottomNav.setVisibility(showBottomNav ? View.VISIBLE : View.GONE);
        binding.bottomNavDivider.setVisibility(showBottomNav ? View.VISIBLE : View.GONE);
    }
}
