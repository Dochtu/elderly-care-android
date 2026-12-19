package com.virhuman.testsdk.ui;

import android.os.Bundle;
import android.util.Log;
import android.view.View;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.fragment.app.FragmentTransaction;
import androidx.lifecycle.Lifecycle;

import com.virhuman.testsdk.R;
import com.virhuman.testsdk.fragments.FeaturesFragment;
import com.virhuman.testsdk.fragments.HomeFragment;
import com.virhuman.testsdk.fragments.MessagesFragment;
import com.virhuman.testsdk.fragments.ProfileFragment;
import com.virhuman.testsdk.utils.FontUtils;

import dagger.hilt.android.AndroidEntryPoint;

/**
 * 主容器 Activity（单 Activity 多 Fragment 架构）：
 * - 采用 hide/show + setMaxLifecycle(STARTED/RESUMED) 复用四个一级 Tab，避免隐藏页在后台触发 onResume；
 * - 结合 onSaveInstanceState Bundle 恢复当前 Tab 索引，并在进程重建后显式隐藏所有非当前 Fragment，解决页面重叠问题。
 */
@AndroidEntryPoint
public class MainContainerActivity extends AppCompatActivity {

    private static final String TAG = "MainContainerActivity";
    private static final int TAB_COUNT = 4;

    private static final String TAG_HOME = "home_fragment";
    private static final String TAG_FEATURES = "features_fragment";
    private static final String TAG_MESSAGES = "messages_fragment";
    private static final String TAG_PROFILE = "profile_fragment";
    private static final String KEY_CURRENT_INDEX = "current_fragment_index";

    private static final long CLICK_INTERVAL_MS = 300L;

    private View navHome;
    private View navFeatures;
    private View navMessages;
    private View navProfile;

    private int currentIndex = 0;
    private boolean isFragmentSwitching = false;
    private long lastClickTime = 0L;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        FontUtils.applyFontScale(this);
        setContentView(R.layout.activity_main_container);

        if (savedInstanceState != null) {
            currentIndex = sanitizeIndex(savedInstanceState.getInt(KEY_CURRENT_INDEX, 0));
        }

        initNavigationViews();
        FragmentManager fragmentManager = getSupportFragmentManager();
        if (savedInstanceState == null) {
            Fragment initialFragment = createFragmentForIndex(currentIndex);
            String tag = getTagForIndex(currentIndex);
            fragmentManager.beginTransaction()
                    .add(R.id.fragment_container, initialFragment, tag)
                    .setMaxLifecycle(initialFragment, Lifecycle.State.RESUMED)
                    .commit();
        } else {
            restoreFragmentsAfterRecreation(fragmentManager, currentIndex);
        }
        setNavSelectedForIndex(currentIndex);
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle outState) {
        super.onSaveInstanceState(outState);
        outState.putInt(KEY_CURRENT_INDEX, currentIndex);
    }

    /**
     * 进程被系统回收重建或配置变更恢复时，FragmentManager 会自动恢复此前已添加的所有 Fragment。
     * 此处显式遍历隐藏所有非当前索引的 Fragment 并将其生命周期上限收敛至 STARTED，彻底消除多页重叠与后台唤醒。
     */
    private void restoreFragmentsAfterRecreation(FragmentManager fragmentManager, int targetIndex) {
        FragmentTransaction transaction = fragmentManager.beginTransaction();
        Fragment targetFragment = null;

        for (int i = 0; i < TAB_COUNT; i++) {
            String tag = getTagForIndex(i);
            Fragment existing = fragmentManager.findFragmentByTag(tag);
            if (i == targetIndex) {
                targetFragment = existing;
            } else if (existing != null) {
                transaction.hide(existing);
                transaction.setMaxLifecycle(existing, Lifecycle.State.STARTED);
            }
        }

        if (targetFragment == null) {
            targetFragment = createFragmentForIndex(targetIndex);
            transaction.add(R.id.fragment_container, targetFragment, getTagForIndex(targetIndex));
        } else {
            transaction.show(targetFragment);
        }
        transaction.setMaxLifecycle(targetFragment, Lifecycle.State.RESUMED);
        transaction.commitNowAllowingStateLoss();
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

    private void switchFragment(int rawIndex, boolean animate) {
        int index = sanitizeIndex(rawIndex);
        if (currentIndex == index) {
            return;
        }

        long now = System.currentTimeMillis();
        if (now - lastClickTime < CLICK_INTERVAL_MS) {
            return;
        }
        lastClickTime = now;

        if (isFinishing() || isDestroyed() || isFragmentSwitching) {
            return;
        }

        try {
            isFragmentSwitching = true;
            FragmentManager fragmentManager = getSupportFragmentManager();
            if (fragmentManager.isStateSaved()) {
                return;
            }

            FragmentTransaction transaction = fragmentManager.beginTransaction();
            if (animate) {
                transaction.setTransition(FragmentTransaction.TRANSIT_FRAGMENT_FADE);
            }

            Fragment oldFragment = fragmentManager.findFragmentByTag(getTagForIndex(currentIndex));
            if (oldFragment != null) {
                transaction.hide(oldFragment);
                transaction.setMaxLifecycle(oldFragment, Lifecycle.State.STARTED);
            }

            String targetTag = getTagForIndex(index);
            Fragment targetFragment = fragmentManager.findFragmentByTag(targetTag);
            if (targetFragment == null) {
                targetFragment = createFragmentForIndex(index);
                transaction.add(R.id.fragment_container, targetFragment, targetTag);
            } else {
                transaction.show(targetFragment);
            }
            transaction.setMaxLifecycle(targetFragment, Lifecycle.State.RESUMED);

            transaction.commit();
            currentIndex = index;
            setNavSelectedForIndex(index);
        } catch (IllegalStateException e) {
            Log.w(TAG, "switchFragment skipped due to state loss", e);
        } finally {
            isFragmentSwitching = false;
        }
    }

    private int sanitizeIndex(int index) {
        return (index >= 0 && index < TAB_COUNT) ? index : 0;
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
            bottomNav.setVisibility(View.GONE);
        }
    }

    public void showBottomNavigation() {
        View bottomNav = findViewById(R.id.bottom_nav);
        if (bottomNav != null && bottomNav.getVisibility() != View.VISIBLE) {
            bottomNav.setVisibility(View.VISIBLE);
        }
    }
}
