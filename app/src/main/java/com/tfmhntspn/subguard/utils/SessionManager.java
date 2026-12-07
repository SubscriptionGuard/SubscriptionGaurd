package com.tfmhntspn.subguard.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.CancellationSignal;
import android.util.Log;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.ContextCompat;
import androidx.credentials.ClearCredentialStateRequest;
import androidx.credentials.CredentialManager;
import androidx.credentials.CredentialManagerCallback;
import androidx.credentials.exceptions.ClearCredentialException;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseAuthInvalidUserException;
import com.google.firebase.auth.FirebaseUser;
import com.tfmhntspn.subguard.fragments.HomeFragment;

/**
 * Centralizes Firebase authentication session persistence, validation,
 * per-user local preference isolation, and clean sign-out.
 */
public final class SessionManager {

    private static final String TAG = "SessionManager";
    private static final String KEY_SESSION_UID = "session_uid";
    private static final String KEY_SESSION_STARTED_AT = "session_started_at";

    private SessionManager() {
    }

    public static boolean isSignedIn() {
        return FirebaseAuth.getInstance().getCurrentUser() != null;
    }

    @Nullable
    public static FirebaseUser getCurrentUser() {
        return FirebaseAuth.getInstance().getCurrentUser();
    }

    /**
     * Initializes or refreshes local session metadata after a successful login or sign-up.
     * Clears cached user preferences whenever a different account signs in so settings
     * (budget, currency, display name, alert toggles) never leak between accounts.
     */
    public static void startSession(
            @NonNull Context context,
            @Nullable FirebaseUser user,
            @Nullable String customDisplayName
    ) {
        if (user == null) return;

        Context appContext = context.getApplicationContext();
        SharedPreferences prefs = appContext.getSharedPreferences(
                HomeFragment.PREFS_NAME,
                Context.MODE_PRIVATE
        );

        String previousUid = prefs.getString(KEY_SESSION_UID, null);
        SharedPreferences.Editor editor = prefs.edit();

        if (previousUid == null || !previousUid.equals(user.getUid())) {
            editor.clear();
        }

        editor.putString(KEY_SESSION_UID, user.getUid());
        editor.putLong(KEY_SESSION_STARTED_AT, System.currentTimeMillis());

        if (customDisplayName != null && !customDisplayName.trim().isEmpty()) {
            editor.putString(HomeFragment.KEY_CUSTOM_NAME, customDisplayName.trim());
        } else {
            editor.remove(HomeFragment.KEY_CUSTOM_NAME);
        }

        editor.apply();
    }

    /**
     * Verifies the persisted Firebase session against the server when online.
     * Only signs out if Firebase explicitly reports that the account is disabled
     * or no longer exists; offline/network failures keep the cached session active.
     */
    public static void validateSession(
            @NonNull Context context,
            @Nullable Runnable onSessionInvalid
    ) {
        FirebaseUser user = getCurrentUser();
        if (user == null) {
            if (onSessionInvalid != null) {
                onSessionInvalid.run();
            }
            return;
        }

        Context appContext = context.getApplicationContext();
        user.reload().addOnFailureListener(error -> {
            if (error instanceof FirebaseAuthInvalidUserException) {
                Log.w(TAG, "Persisted session is no longer valid; signing out.", error);
                signOut(appContext);
                if (onSessionInvalid != null) {
                    onSessionInvalid.run();
                }
            }
        });
    }

    /**
     * Ends the current session by clearing local cached preferences, signing out of
     * Firebase Auth, and clearing Android Credential Manager state.
     */
    public static void signOut(@NonNull Context context) {
        Context appContext = context.getApplicationContext();

        clearLocalSession(appContext);
        FirebaseAuth.getInstance().signOut();

        try {
            CredentialManager credentialManager = CredentialManager.create(appContext);
            credentialManager.clearCredentialStateAsync(
                    new ClearCredentialStateRequest(),
                    new CancellationSignal(),
                    ContextCompat.getMainExecutor(appContext),
                    new CredentialManagerCallback<Void, ClearCredentialException>() {
                        @Override
                        public void onResult(Void result) {
                            // Credential state cleared.
                        }

                        @Override
                        public void onError(@NonNull ClearCredentialException e) {
                            Log.d(TAG, "Unable to clear credential state: " + e.getMessage());
                        }
                    }
            );
        } catch (Exception e) {
            Log.d(TAG, "CredentialManager clear skipped: " + e.getMessage());
        }
    }

    public static void clearLocalSession(@NonNull Context context) {
        context.getApplicationContext()
                .getSharedPreferences(HomeFragment.PREFS_NAME, Context.MODE_PRIVATE)
                .edit()
                .clear()
                .apply();
    }
}
