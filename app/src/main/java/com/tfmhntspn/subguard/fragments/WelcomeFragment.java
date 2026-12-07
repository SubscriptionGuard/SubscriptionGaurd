package com.tfmhntspn.subguard.fragments;

import android.animation.ValueAnimator;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.animation.LinearInterpolator;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.view.WindowCompat;
import androidx.core.view.WindowInsetsControllerCompat;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;

import com.tfmhntspn.subguard.R;
import com.tfmhntspn.subguard.databinding.FragmentWelcomeBinding;
import com.tfmhntspn.subguard.utils.SessionManager;

import java.util.ArrayList;
import java.util.List;

public class WelcomeFragment extends Fragment {

    private FragmentWelcomeBinding binding;

    private final List<ValueAnimator> rowAnimators =
            new ArrayList<>();

    private int previousStatusBarColor;
    private int previousNavigationBarColor;

    private boolean previousLightStatusBar;
    private boolean previousLightNavigationBar;

    private boolean barsChanged = false;

    @Nullable
    @Override
    public View onCreateView(
            @NonNull LayoutInflater inflater,
            @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {

        binding = FragmentWelcomeBinding.inflate(
                inflater, container, false);

        return binding.getRoot();
    }

    @Override
    public void onViewCreated(
            @NonNull View view,
            @Nullable Bundle savedInstanceState) {

        super.onViewCreated(view, savedInstanceState);

        if (SessionManager.isSignedIn()) {
            NavController navController = NavHostFragment.findNavController(this);
            if (navController.getCurrentDestination() != null
                    && navController.getCurrentDestination().getId() == R.id.welcomeFragment) {
                navController.navigate(R.id.action_welcomeFragment_to_homeFragment);
            }
            return;
        }

        binding.btnLogIn.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(
                        R.id.action_welcomeFragment_to_loginFragment
                ));

        binding.btnCreateAccount.setOnClickListener(v ->
                NavHostFragment.findNavController(this).navigate(
                        R.id.action_welcomeFragment_to_signUpFragment
                ));

        // Start scrolling after the rows have been measured
        binding.brandWall.post(() -> {

            if (binding == null) return;

            animateRow(binding.brandRowOne, false, 20000);
            animateRow(binding.brandRowTwo, true, 24000);
            animateRow(binding.brandRowThree, false, 22000);
        });
    }

    private void animateRow(
            HorizontalScrollView scrollView,
            boolean reverse,
            long duration) {

        LinearLayout row =
                (LinearLayout) scrollView.getChildAt(0);

        int originalCount = row.getChildCount();

        if (originalCount == 0) return;

        List<ImageView> originalTiles = new ArrayList<>();

        int loopWidth = 0;

        // Get the original tiles and their total width
        for (int i = 0; i < originalCount; i++) {

            ImageView tile = (ImageView) row.getChildAt(i);

            originalTiles.add(tile);

            LinearLayout.LayoutParams params =
                    (LinearLayout.LayoutParams)
                            tile.getLayoutParams();

            loopWidth += tile.getWidth()
                    + params.leftMargin
                    + params.rightMargin;
        }

        if (loopWidth <= 0) return;

        // Add enough copies to keep the screen filled
        int copies = (int) Math.ceil(
                (double) scrollView.getWidth() / loopWidth
        ) + 1;

        for (int copy = 0; copy < copies; copy++) {

            for (ImageView original : originalTiles) {

                ImageView duplicate =
                        new ImageView(requireContext());

                duplicate.setLayoutParams(
                        new LinearLayout.LayoutParams(
                                (LinearLayout.LayoutParams)
                                        original.getLayoutParams()
                        )
                );

                Drawable image = original.getDrawable();

                if (image != null) {

                    duplicate.setImageDrawable(
                            image.getConstantState() != null
                                    ? image.getConstantState()
                                    .newDrawable().mutate()
                                    : image
                    );
                }

                Drawable background = original.getBackground();

                if (background != null
                        && background.getConstantState() != null) {

                    duplicate.setBackground(
                            background.getConstantState()
                                    .newDrawable().mutate()
                    );
                }

                ColorStateList tint =
                        original.getBackgroundTintList();

                duplicate.setBackgroundTintList(tint);

                duplicate.setScaleType(
                        original.getScaleType()
                );

                duplicate.setPadding(
                        original.getPaddingLeft(),
                        original.getPaddingTop(),
                        original.getPaddingRight(),
                        original.getPaddingBottom()
                );

                duplicate.setImportantForAccessibility(
                        View.IMPORTANT_FOR_ACCESSIBILITY_NO
                );

                row.addView(duplicate);
            }
        }

        final int distance = loopWidth;

        scrollView.post(() -> {

            if (binding == null) return;

            ValueAnimator animator = reverse
                    ? ValueAnimator.ofInt(distance, 0)
                    : ValueAnimator.ofInt(0, distance);

            animator.setDuration(duration);
            animator.setInterpolator(new LinearInterpolator());
            animator.setRepeatCount(ValueAnimator.INFINITE);
            animator.setRepeatMode(ValueAnimator.RESTART);

            animator.addUpdateListener(animation ->
                    scrollView.scrollTo(
                            (int) animation.getAnimatedValue(),
                            0
                    ));

            rowAnimators.add(animator);

            animator.start();

            if (!isResumed()) {
                animator.pause();
            }
        });
    }

    @Override
    public void onResume() {
        super.onResume();

        if (SessionManager.isSignedIn()) {
            return;
        }

        applyDarkSystemBars();

        for (ValueAnimator animator : rowAnimators) {
            if (animator.isPaused()) {
                animator.resume();
            }
        }
    }

    @Override
    public void onPause() {

        for (ValueAnimator animator : rowAnimators) {
            if (animator.isRunning()) {
                animator.pause();
            }
        }

        restoreSystemBars();

        super.onPause();
    }

    private void applyDarkSystemBars() {

        Window window = requireActivity().getWindow();

        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(
                        window, window.getDecorView());

        if (!barsChanged) {

            previousStatusBarColor =
                    window.getStatusBarColor();

            previousNavigationBarColor =
                    window.getNavigationBarColor();

            previousLightStatusBar =
                    controller.isAppearanceLightStatusBars();

            previousLightNavigationBar =
                    controller.isAppearanceLightNavigationBars();

            barsChanged = true;
        }

        int background = Color.parseColor("#FFFFFF");

        window.setStatusBarColor(background);
        window.setNavigationBarColor(background);

        controller.setAppearanceLightStatusBars(true);
        controller.setAppearanceLightNavigationBars(true);
    }

    private void restoreSystemBars() {

        if (!barsChanged || !isAdded()) return;

        Window window = requireActivity().getWindow();

        window.setStatusBarColor(previousStatusBarColor);
        window.setNavigationBarColor(previousNavigationBarColor);

        WindowInsetsControllerCompat controller =
                WindowCompat.getInsetsController(
                        window, window.getDecorView());

        controller.setAppearanceLightStatusBars(
                previousLightStatusBar);

        controller.setAppearanceLightNavigationBars(
                previousLightNavigationBar);

        barsChanged = false;
    }

    @Override
    public void onDestroyView() {

        // Stop animations when leaving the welcome screen
        for (ValueAnimator animator : rowAnimators) {
            animator.cancel();
        }

        rowAnimators.clear();

        restoreSystemBars();

        super.onDestroyView();

        binding = null;
    }
}