package com.virhuman.testsdk.ui;

import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;

import android.os.Bundle;
import android.util.Log;
import android.view.View;

import com.virhuman.testsdk.R;
import com.virhuman.testsdk.fragments.FeaturesFragment;
import com.virhuman.testsdk.fragments.HomeFragment;
import com.virhuman.testsdk.fragments.MessagesFragment;
import com.virhuman.testsdk.fragments.ProfileFragment;

public class MainContainerActivity extends AppCompatActivity {

    private View navHome;
    private View navFeatures;
    private View navMessages;
    private View navProfile;

    private static final String TAG_HOME = "home_fragment";
    private static final String TAG_FEATURES = "features_fragment";
    private static final String TAG_MESSAGES = "messages_fragment";
    private static final String TAG_PROFILE = "profile_fragment";
    private static final String KEY_CURRENT_INDEX = "current_fragment_index";

    private int currentIndex = 0;
    private boolean isFragmentSwitching = false;
    private static final long CLICK_INTERVAL = 300L;
    private long lastClickTime = 0;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        com.virhuman.testsdk.utils.FontUtils.applyFontScale(this);
        setContentView(R.layout.activity_main_container);

        if (savedInstanceState != null) {
            currentIndex = savedInstanceState.getInt(KEY_CURRENT_INDEX, 0);
        }

        initNavigationViews();
        if (savedInstanceState == null) {
            Fragment fragment = createFragmentForIndex(currentIndex);
            FragmentManager fragmentManager = getSupportFragmentManager();
            FragmentTransaction transaction = fragmentManager.beginTransaction();
            transaction.add(R.id.fragment_container, fragment, getTagForIndex(currentIndex));
            transaction.commit();
        } else {
            FragmentManager fragmentManager = getSupportFragmentManager();
            String expectedTag = getTagForIndex(currentIndex);
            Fragment existingFragment = fragmentManager.findFragmentByTag(expectedTag);
            if (existingFragment == null) {
                recoverFragmentState(fragmentManager, currentIndex);
            }
        }
        setNavSelectedForIndex(currentIndex);
    }

    @Override
    protected void onSaveInstanceState(Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_CURRENT_INDEX, currentIndex);
    }

    private void initNavigationViews() {
        navHome = findViewById(R.id.nav_home);
        navFeatures = findViewById(R.id.nav_features);
        navMessages = findViewById(R.id.nav_messages);
        navProfile = findViewById(R.id.nav_profile);

        if (navHome != null) {
            navHome.setOnClickListener(v -> switchFragment(0, true));
        }
        if (navFeatures != null) {
            navFeatures.setOnClickListener(v -> switchFragment(1, true));
        }
        if (navMessages != null) {
            navMessages.setOnClickListener(v -> switchFragment(2, true));
        }
        if (navProfile != null) {
            navProfile.setOnClickListener(v -> switchFragment(3, true));
        }
    }

    private void switchFragment(int index, boolean animate) {
        if (currentIndex == index) {
            return;
        }

        long currentTime = System.currentTimeMillis();
        if (currentTime - lastClickTime < CLICK_INTERVAL) {
            return;
        }
        lastClickTime = currentTime;

        if (isFinishing() || isDestroyed()) {
            return;
        }

        if (isFragmentSwitching) {
            return;
        }

        try {
            isFragmentSwitching = true;
            FragmentManager fragmentManager = getSupportFragmentManager();

            if (fragmentManager.isStateSaved()) {
                isFragmentSwitching = false;
                return;
            }

            FragmentTransaction transaction = fragmentManager.beginTransaction();

            if (animate) {
                transaction.setTransition(FragmentTransaction.TRANSIT_FRAGMENT_FADE);
            }

            Fragment oldFragment = fragmentManager.findFragmentByTag(getTagForIndex(currentIndex));
            if (oldFragment != null) {
                transaction.hide(oldFragment);
            }

            String tag = getTagForIndex(index);
            Fragment fragment = fragmentManager.findFragmentByTag(tag);

            if (fragment == null) {
                fragment = createFragmentForIndex(index);
                transaction.add(R.id.fragment_container, fragment, tag);
            } else {
                transaction.show(fragment);
            }

            if (!isFinishing() && !isDestroyed() && !fragmentManager.isStateSaved()) {
                transaction.commitAllowingStateLoss();
            }

            currentIndex = index;
            setNavSelectedForIndex(index);
        } catch (IllegalStateException e) {
            e.printStackTrace();
        } finally {
            isFragmentSwitching = false;
        }
    }

    private void recoverFragmentState(FragmentManager fragmentManager, int index) {
        try {
            FragmentTransaction transaction = fragmentManager.beginTransaction();

            for (int i = 0; i < 4; i++) {
                Fragment existing = fragmentManager.findFragmentByTag(getTagForIndex(i));
                if (existing != null) {
                    transaction.remove(existing);
                }
            }

            Fragment fragment = createFragmentForIndex(index);
            transaction.add(R.id.fragment_container, fragment, getTagForIndex(index));
            transaction.commitAllowingStateLoss();
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    private String getTagForIndex(int index) {
        switch (index) {
            case 0:
                return TAG_HOME;
            case 1:
                return TAG_FEATURES;
            case 2:
                return TAG_MESSAGES;
            case 3:
                return TAG_PROFILE;
            default:
                return TAG_HOME;
        }
    }

    private Fragment createFragmentForIndex(int index) {
        switch (index) {
            case 0:
                return new HomeFragment();
            case 1:
                return new FeaturesFragment();
            case 2:
                return new MessagesFragment();
            case 3:
                return new ProfileFragment();
            default:
                return new HomeFragment();
        }
    }

    private void setNavSelectedForIndex(int index) {
        if (navHome != null) {
            navHome.setSelected(index == 0);
        }
        if (navFeatures != null) {
            navFeatures.setSelected(index == 1);
        }
        if (navMessages != null) {
            navMessages.setSelected(index == 2);
        }
        if (navProfile != null) {
            navProfile.setSelected(index == 3);
        }
    }

    public void hideBottomNavigation() {
        View bottomNav = findViewById(R.id.bottom_nav);
        if (bottomNav != null && bottomNav.getVisibility() != View.GONE) {
            Log.d("MainContainerActivity", "隐藏底部导航栏");
            bottomNav.setVisibility(View.GONE);
        }
    }

    public void showBottomNavigation() {
        View bottomNav = findViewById(R.id.bottom_nav);
        if (bottomNav != null && bottomNav.getVisibility() != View.VISIBLE) {
            Log.d("MainContainerActivity", "显示底部导航栏");
            bottomNav.setVisibility(View.VISIBLE);
        }
    }
}
