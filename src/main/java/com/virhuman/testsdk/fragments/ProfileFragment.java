package com.virhuman.testsdk.fragments;

import android.app.AlertDialog;
import android.content.Intent;
import android.content.Context;
import android.media.AudioManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.EditText;
import android.widget.ImageButton;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.Fragment;
import androidx.core.content.ContextCompat;

import com.bumptech.glide.Glide;
import com.bumptech.glide.request.RequestOptions;

import com.virhuman.testsdk.BuildConfig;
import com.virhuman.testsdk.R;
import com.virhuman.testsdk.net.DeviceApi;
import com.virhuman.testsdk.net.UserApi;
import com.virhuman.testsdk.utils.AuthStore;
import android.text.TextUtils;
import android.graphics.Bitmap;
import android.provider.MediaStore;
import java.io.FileOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import androidx.core.app.ActivityCompat;
import androidx.core.content.ContextCompat;
import android.Manifest;
import android.content.pm.PackageManager;
import android.util.Log;

public class ProfileFragment extends Fragment {

    private TextView tvUserName;
    private TextView tvUsageDays;
    private TextView tvFavoritesCount;
    private TextView tvFontPreview;
    private TextView tvVolumeValue;
    private TextView optionFontStandard;
    private TextView optionFontLarge;
    private TextView optionFontExtra;
    private TextView optionFontHuge;
    private SeekBar volumeSeekBar;
    private ImageButton btnEditProfile;
    private ImageView imgDialogAvatar;
    private AlertDialog currentEditDialog;
    private View currentDialogView;

    private View btnEnjoyLife;
    private View btnEmergencyCall;
    private View btnWatchTutorial;
    private View btnFamilyBinding;
    private View btnFallDetection;
    private View rowPrivacy;
    private View rowAbout;
    private View rowLogout;
    private View rowDelete;

    private UserApi.UserInfoResponse.UserData userData;
    private static final int REQ_CAMERA = 0x4001;
    private static final int REQ_PICK = 0x4002;
    private static final int REQ_PERM_CAMERA = 0x5001;
    private static final int REQ_PERM_READ = 0x5002;
    private static final String TAG = "ProfileFragment";
    private java.io.File pendingAvatarFile = null;

    private void safeRunOnUiThread(Runnable action) {
        android.app.Activity activity = getActivity();
        if (activity != null && !activity.isFinishing() && !activity.isDestroyed()) {
            activity.runOnUiThread(action);
        }
    }

    private boolean isFragmentSafe() {
        return isAdded() && getContext() != null && !isDetached();
    }

    @Nullable
    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container,
            @Nullable Bundle savedInstanceState) {
        View view = inflater.inflate(R.layout.fragment_profile, container, false);

        initProfileContent(view);
        initActionCards(view);

        recordCurrentFavoritesTimestamp();
        fetchUserInfo();

        return view;
    }

    private void fetchUserInfo() {
        Context context = getContext();
        if (context == null) {
            return;
        }

        String token = AuthStore.getToken(context);
        if (TextUtils.isEmpty(token)) {
            Log.i(TAG, "fetchUserInfo: 本地无 token，跳过获取用户信息网络请求（非登录态）");
            return;
        }

        UserApi.getUserInfo(requireContext(), new UserApi.UserInfoCallback() {
            @Override
            public void onSuccess(UserApi.UserInfoResponse response) {
                safeRunOnUiThread(() -> {
                    if (!isFragmentSafe())
                        return;
                    if (response != null && response.data != null) {
                        updateProfileUI(response.data);
                    } else {
                        Toast.makeText(requireContext(), "获取用户信息失败：数据为空", Toast.LENGTH_SHORT).show();
                    }
                });
            }

            @Override
            public void onFailure(String errorMessage, Throwable t) {
                safeRunOnUiThread(() -> {
                    if (!isFragmentSafe())
                        return;

                    boolean tokenExpired = errorMessage != null
                            && (errorMessage.contains("未授权") || errorMessage.contains("401")
                                    || errorMessage.contains("token 已过期"));

                    if (tokenExpired) {
                        Log.w(TAG, "用户信息接口返回未授权，清理本地登录态并跳转登录页: " + errorMessage);
                        AuthStore.clear(requireContext());
                        Toast.makeText(requireContext(), "登录已过期，请重新登录", Toast.LENGTH_SHORT).show();
                        try {
                            Intent intent = new Intent(requireContext(),
                                    Class.forName("com.virhuman.testsdk.ui.AuthActivity"));
                            intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK
                                    | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                            startActivity(intent);
                            if (getActivity() != null) {
                                getActivity().finish();
                            }
                        } catch (Exception e) {
                            Log.e(TAG, "跳转到登录页失败", e);
                        }
                    } else {
                        Log.e(TAG, "获取用户信息失败: " + errorMessage, t);
                    }
                });
            }
        });
    }

    private void updateProfileUI(UserApi.UserInfoResponse.UserData userData) {
        if (userData == null)
            return;

        this.userData = userData;

        // 用服务端返回的真实用户名覆盖本地显示，同时更新到 AuthStore 方便其他页面读取
        String displayName = null;
        if (userData.username != null && !userData.username.trim().isEmpty()) {
            displayName = userData.username;
        } else if (userData.realname != null && !userData.realname.trim().isEmpty()) {
            displayName = userData.realname;
        } else if (userData.account != null && !userData.account.trim().isEmpty()) {
            displayName = userData.account;
        } else if (userData.phone != null && !userData.phone.trim().isEmpty()) {
            displayName = userData.phone;
        }

        if (displayName != null && tvUserName != null) {
            tvUserName.setText(displayName);
        }

        // 将最新用户资料同步到 AuthStore，避免下次进入仍然是旧数据
        try {
            String token = AuthStore.getToken(requireContext());
            AuthStore.saveAuthWithTimestamp(requireContext(),
                    token,
                    userData.id,
                    userData.account,
                    userData.username != null ? userData.username : userData.realname,
                    userData.avatar);
        } catch (Exception e) {
            Log.w(TAG, "同步用户资料到 AuthStore 失败", e);
        }

        if (tvUsageDays != null) {
            tvUsageDays.setText(getString(R.string.profile_used_days, 1));
        }

        try {
            View rootView = getView();
            if (rootView != null) {
                ImageView headerAvatar = rootView.findViewById(R.id.img_avatar);
                if (headerAvatar != null) {
                    String avatarUrl = userData.avatar;
                    if (avatarUrl != null && !avatarUrl.trim().isEmpty()) {
                        Glide.with(this)
                                .load(avatarUrl)
                                .apply(new RequestOptions().placeholder(R.drawable.ic_profile_avatar_placeholder)
                                        .error(R.drawable.ic_profile_avatar_placeholder).circleCrop())
                                .into(headerAvatar);
                    } else {
                        headerAvatar.setImageResource(R.drawable.ic_profile_avatar_placeholder);
                    }
                }
            }
        } catch (Exception ignored) {
        }
    }

    private int calculateUsedDays(String createTime) {
        if (createTime == null || createTime.isEmpty()) {
            return 1;
        }

        try {
            String datePart = createTime;
            if (datePart.contains("T")) {
                datePart = datePart.split("T")[0];
            } else if (datePart.contains(" ")) {
                datePart = datePart.split(" ")[0];
            }

            String[] parts = datePart.split("-");
            if (parts.length < 3) {
                return 1;
            }

            int year = Integer.parseInt(parts[0]);
            int month = Integer.parseInt(parts[1]);
            int day = Integer.parseInt(parts[2]);

            java.util.Calendar createCal = java.util.Calendar.getInstance();
            createCal.set(year, month - 1, day, 0, 0, 0);
            createCal.set(java.util.Calendar.MILLISECOND, 0);

            java.util.Calendar nowCal = java.util.Calendar.getInstance();
            nowCal.set(java.util.Calendar.HOUR_OF_DAY, 0);
            nowCal.set(java.util.Calendar.MINUTE, 0);
            nowCal.set(java.util.Calendar.SECOND, 0);
            nowCal.set(java.util.Calendar.MILLISECOND, 0);

            long diffMillis = nowCal.getTimeInMillis() - createCal.getTimeInMillis();
            long diffDays = diffMillis / (24 * 60 * 60 * 1000);

            return (int) (diffDays + 1);
        } catch (Exception e) {
            Log.e(TAG, "计算使用天数失败", e);
            return 1;
        }
    }

    private void updateFavoritesCount() {
        String token = com.virhuman.testsdk.utils.AuthStore.getToken(requireContext());
        if (token == null || token.trim().isEmpty()) {
            if (tvFavoritesCount != null) {
                tvFavoritesCount.setText(getString(R.string.profile_my_likes, 0));
            }
            return;
        }

        UserApi.getUserFavorites(requireContext(), new UserApi.FavoritesCallback() {
            @Override
            public void onSuccess(UserApi.FavoritesResponse response) {
                safeRunOnUiThread(() -> {
                    if (!isFragmentSafe())
                        return;
                    int favoriteCount = 0;
                    if (response != null && response.data != null) {
                        favoriteCount = response.data.size();
                    }
                    if (tvFavoritesCount != null) {
                        tvFavoritesCount.setText(getString(R.string.profile_my_likes, favoriteCount));
                    }
                    recordCurrentFavoritesTimestamp();
                });
            }

            @Override
            public void onFailure(String errorMessage, Throwable t) {
                safeRunOnUiThread(() -> {
                    if (!isFragmentSafe())
                        return;
                    if (tvFavoritesCount != null) {
                        tvFavoritesCount.setText(getString(R.string.profile_my_likes, 0));
                    }
                });
            }
        });
    }

    private boolean hasFavoritesChanged() {
        try {
            android.content.SharedPreferences prefs = requireContext().getSharedPreferences("favorites_prefs",
                    Context.MODE_PRIVATE);
            long lastChange = prefs.getLong("last_favorites_change", 0);
            long lastKnownChange = prefs.getLong("last_known_favorites_change", 0);
            return lastChange > lastKnownChange;
        } catch (Exception e) {
            return false;
        }
    }

    private void recordCurrentFavoritesTimestamp() {
        try {
            android.content.SharedPreferences prefs = requireContext().getSharedPreferences("favorites_prefs",
                    Context.MODE_PRIVATE);
            long lastChange = prefs.getLong("last_favorites_change", 0);
            prefs.edit().putLong("last_known_favorites_change", lastChange).apply();
        } catch (Exception e) {
        }
    }

    @Override
    public void onResume() {
        super.onResume();

        if (currentEditDialog != null && currentEditDialog.isShowing()) {
            if (imgDialogAvatar == null || imgDialogAvatar.getWindowToken() == null) {
                Log.w(TAG, "Dialog is showing but imgDialogAvatar is invalid, attempting to reattach");
                View dialogView = currentEditDialog.findViewById(android.R.id.content);
                if (dialogView != null) {
                    imgDialogAvatar = dialogView.findViewById(R.id.img_dialog_avatar);
                    if (imgDialogAvatar != null) {
                        Log.i(TAG, "Successfully reattached imgDialogAvatar");
                    } else {
                        Log.e(TAG, "Failed to reattach imgDialogAvatar");
                    }
                }
            }
        }

        try {
            AudioManager audioManager = (AudioManager) requireContext().getSystemService(Context.AUDIO_SERVICE);
            if (audioManager != null && volumeSeekBar != null && tvVolumeValue != null) {
                int maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
                int curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
                volumeSeekBar.setMax(maxVol);
                volumeSeekBar.setProgress(curVol);
                int percent = maxVol > 0 ? (curVol * 100 / maxVol) : 0;
                tvVolumeValue.setText(percent + "%");
            }
        } catch (Exception ignored) {
        }

        if (hasFavoritesChanged()) {
            updateFavoritesCount();
        }
    }

    private void initProfileContent(View view) {
        tvUserName = view.findViewById(R.id.tv_user_name);
        tvUsageDays = view.findViewById(R.id.tv_usage_days);
        tvFavoritesCount = view.findViewById(R.id.tv_favorites_count);
        tvFontPreview = view.findViewById(R.id.tv_font_preview);
        tvVolumeValue = view.findViewById(R.id.tv_volume_value);
        optionFontStandard = view.findViewById(R.id.option_font_standard);
        optionFontLarge = view.findViewById(R.id.option_font_large);
        optionFontExtra = view.findViewById(R.id.option_font_extra);
        optionFontHuge = view.findViewById(R.id.option_font_huge);
        volumeSeekBar = view.findViewById(R.id.seek_volume);
        btnEditProfile = view.findViewById(R.id.btn_edit_profile);

        if (tvUserName == null || tvUsageDays == null || tvFavoritesCount == null
                || tvFontPreview == null || tvVolumeValue == null
                || optionFontStandard == null || optionFontLarge == null
                || optionFontExtra == null || optionFontHuge == null
                || volumeSeekBar == null || btnEditProfile == null) {
            Log.e(TAG, "initProfileContent: 部分视图未找到");
        }

        if (tvUserName != null) {
            // 优先使用 SharedPreferences 中保存的真实账号信息（来自登录接口返回），
            // 避免硬编码的"张大爷"误导用户。当获取用户信息接口返回后会进一步更新。
            String savedAccount = AuthStore.getUsername(requireContext());
            String savedNickname = AuthStore.getNickname(requireContext());
            String displayName = savedNickname != null && !savedNickname.trim().isEmpty()
                    ? savedNickname
                    : (savedAccount != null && !savedAccount.trim().isEmpty() ? savedAccount : getString(R.string.profile_default_user_name));
            tvUserName.setText(displayName);
        }

        if (tvUsageDays != null) {
            tvUsageDays.setText(getString(R.string.profile_used_days, 1));
        }

        updateFavoritesCount();

        if (btnEditProfile != null) {
            btnEditProfile.setOnClickListener(v -> showEditProfileDialog());
        }

        View.OnClickListener fontClickListener = v -> {
            String label = "";
            float previewSize = 14f;
            float scale = 1.0f;
            TextView targetOption = null;
            if (v == optionFontStandard) {
                label = "标准";
                previewSize = 14f;
                scale = 1.0f;
                targetOption = optionFontStandard;
            } else if (v == optionFontLarge) {
                label = "大";
                previewSize = 20f;
                scale = 1.05f;
                targetOption = optionFontLarge;
            } else if (v == optionFontExtra) {
                label = "特大";
                previewSize = 24f;
                scale = 1.15f;
                targetOption = optionFontExtra;
            } else if (v == optionFontHuge) {
                label = "超大";
                previewSize = 30f;
                scale = 1.25f;
                targetOption = optionFontHuge;
            }
            if (targetOption != null) {
                showFontApplyDialog(targetOption, label, previewSize, scale);
            }
        };
        if (optionFontStandard != null)
            optionFontStandard.setOnClickListener(fontClickListener);
        if (optionFontLarge != null)
            optionFontLarge.setOnClickListener(fontClickListener);
        if (optionFontExtra != null)
            optionFontExtra.setOnClickListener(fontClickListener);
        if (optionFontHuge != null)
            optionFontHuge.setOnClickListener(fontClickListener);

        float savedScale = com.virhuman.testsdk.utils.FontUtils.getSavedFontScale(requireContext());
        if (Math.abs(savedScale - 1.05f) < 0.01f) {
            setFontOptionWithoutPrompt(optionFontLarge, 20f, 1.05f);
        } else if (Math.abs(savedScale - 1.15f) < 0.01f) {
            setFontOptionWithoutPrompt(optionFontExtra, 24f, 1.15f);
        } else if (Math.abs(savedScale - 1.25f) < 0.01f) {
            setFontOptionWithoutPrompt(optionFontHuge, 30f, 1.25f);
        } else {
            setFontOptionWithoutPrompt(optionFontStandard, 14f, 1.0f);
        }

        final AudioManager audioManager = (AudioManager) requireContext().getSystemService(Context.AUDIO_SERVICE);
        if (audioManager != null && volumeSeekBar != null && tvVolumeValue != null) {
            final int maxVol = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
            int curVol = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC);
            volumeSeekBar.setMax(maxVol);
            volumeSeekBar.setProgress(curVol);
            int percent = maxVol > 0 ? (curVol * 100 / maxVol) : 0;
            tvVolumeValue.setText(percent + "%");

            volumeSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    if (fromUser) {
                        try {
                            audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, progress, 0);
                            Log.d("ProfileFragment", "System volume set to: " + progress + "/" + maxVol);
                        } catch (Exception e) {
                            Log.w("ProfileFragment", "Failed to set system volume", e);
                        }
                    }

                    int p = maxVol > 0 ? (progress * 100 / maxVol) : 0;
                    tvVolumeValue.setText(p + "%");
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                    Log.d("ProfileFragment", "Started tracking volume seekbar");
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                    try {
                        int finalProgress = seekBar.getProgress();
                        audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, finalProgress,
                                AudioManager.FLAG_PLAY_SOUND);
                        Log.d("ProfileFragment", "Final system volume set to: " + finalProgress + "/" + maxVol);

                        int p = maxVol > 0 ? (finalProgress * 100 / maxVol) : 0;
                        tvVolumeValue.setText(p + "%");
                    } catch (Exception e) {
                        Log.w("ProfileFragment", "Failed to set final system volume", e);
                    }
                }
            });
        } else {
            volumeSeekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {

                @Override
                public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
                    tvVolumeValue.setText(progress + "%");
                }

                @Override
                public void onStartTrackingTouch(SeekBar seekBar) {
                }

                @Override
                public void onStopTrackingTouch(SeekBar seekBar) {
                }

            });
            volumeSeekBar.setProgress(70);
        }
    }

    private void initActionCards(View view) {
        btnEnjoyLife = view.findViewById(R.id.btn_enjoy_life);
        btnEmergencyCall = view.findViewById(R.id.btn_emergency_call);
        btnWatchTutorial = view.findViewById(R.id.btn_watch_tutorial);
        btnFamilyBinding = view.findViewById(R.id.btn_family_binding);
        btnFallDetection = view.findViewById(R.id.btn_fall_detection);
        rowPrivacy = view.findViewById(R.id.row_privacy);
        rowAbout = view.findViewById(R.id.row_about);
        rowLogout = view.findViewById(R.id.row_logout);

        if (btnEnjoyLife != null) {
            btnEnjoyLife.setOnClickListener(v -> {
                if (!isFragmentSafe())
                    return;
                Intent intent = new Intent(requireContext(), com.virhuman.testsdk.ui.FavoritesActivity.class);
                startActivity(intent);
            });
        }

        View.OnClickListener emergencyClickListener = v -> {
            if (!isFragmentSafe())
                return;
            Intent dialIntent = new Intent(Intent.ACTION_DIAL, Uri.parse("tel:120"));
            startActivity(dialIntent);
        };
        if (btnEmergencyCall != null)
            btnEmergencyCall.setOnClickListener(emergencyClickListener);

        View.OnClickListener tutorialClickListener = v -> {
            if (!isFragmentSafe())
                return;
            String url = BuildConfig.CARE_TUTORIAL_VIDEO_URL;
            android.content.Intent intent = new android.content.Intent(requireContext(),
                    com.virhuman.testsdk.ui.VideoPlayerActivity.class);
            intent.putExtra(com.virhuman.testsdk.ui.VideoPlayerActivity.EXTRA_URL, url);
            startActivity(intent);
        };
        if (btnWatchTutorial != null)
            btnWatchTutorial.setOnClickListener(tutorialClickListener);

        View.OnClickListener familyBindingClickListener = v -> {
            try {
                if (!isFragmentSafe())
                    return;
                View dialogView = getLayoutInflater().inflate(R.layout.dialog_family_binding, null);
                android.widget.TextView tvBindCode = dialogView.findViewById(R.id.tv_bind_code);
                android.widget.TextView tvExpireTime = dialogView.findViewById(R.id.tv_expire_time);
                android.widget.TextView tvMsg = dialogView.findViewById(R.id.tv_family_msg);
                Button btnClose = dialogView.findViewById(R.id.btn_close_family);
                Button btnRefresh = dialogView.findViewById(R.id.btn_refresh_code);

                final AlertDialog dialog = new AlertDialog.Builder(requireContext())
                        .setView(dialogView)
                        .setCancelable(true)
                        .create();
                if (dialog.getWindow() != null) {
                    dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
                }

                if (btnClose != null)
                    btnClose.setOnClickListener(x -> dialog.dismiss());

                if (btnRefresh != null) {
                    btnRefresh.setOnClickListener(x -> {
                        fetchBindCode(tvBindCode, tvExpireTime);
                    });
                }

                dialog.show();

                fetchBindCode(tvBindCode, tvExpireTime);
            } catch (Exception e) {
                if (isFragmentSafe()) {
                    Toast.makeText(requireContext(), "无法打开家人绑定", Toast.LENGTH_SHORT).show();
                }
            }
        };
        if (btnFamilyBinding != null)
            btnFamilyBinding.setOnClickListener(familyBindingClickListener);

        View.OnClickListener fallDetectionClickListener = v -> {
            if (!isFragmentSafe())
                return;
            try {
                Intent intent = new Intent(requireContext(), com.virhuman.testsdk.ui.FallDetectionActivity.class);
                startActivity(intent);
            } catch (Exception e) {
                Toast.makeText(requireContext(), "无法打开跌倒检测", Toast.LENGTH_SHORT).show();
            }
        };
        if (btnFallDetection != null)
            btnFallDetection.setOnClickListener(fallDetectionClickListener);

        View.OnClickListener privacyClickListener = v -> {
            try {
                if (!isFragmentSafe())
                    return;
                startActivity(new android.content.Intent(requireContext(),
                        com.virhuman.testsdk.ui.PrivacySettingsActivity.class));
            } catch (Exception e) {
                if (isFragmentSafe()) {
                    Toast.makeText(requireContext(), R.string.profile_privacy, Toast.LENGTH_SHORT).show();
                }
            }
        };
        if (rowPrivacy != null)
            rowPrivacy.setOnClickListener(privacyClickListener);

        View.OnClickListener aboutClickListener = v -> {
            if (!isFragmentSafe())
                return;
            startActivity(new android.content.Intent(requireContext(), com.virhuman.testsdk.ui.AboutActivity.class));
        };
        if (rowAbout != null)
            rowAbout.setOnClickListener(aboutClickListener);

        if (rowLogout != null) {
            rowLogout.setOnClickListener(v -> showLogoutConfirmDialog());
        }

        rowDelete = view.findViewById(R.id.row_delete);
        if (rowDelete != null) {
            rowDelete.setOnClickListener(v -> showDeleteConfirmDialog());
        }
    }

    private void showLogoutConfirmDialog() {
        try {
            if (!isFragmentSafe())
                return;
            View dialogView = getLayoutInflater().inflate(R.layout.dialog_restart_confirm, null);
            android.widget.TextView tvTitle = dialogView.findViewById(R.id.dialog_title);
            android.widget.TextView tvMessage = dialogView.findViewById(R.id.dialog_message);
            android.widget.TextView btnLater = dialogView.findViewById(R.id.btn_later);
            android.widget.TextView btnRestart = dialogView.findViewById(R.id.btn_restart);

            if (tvTitle == null || tvMessage == null || btnLater == null || btnRestart == null) {
                Log.e(TAG, "showLogoutConfirmDialog: 查找视图失败");
                return;
            }

            tvTitle.setText("提示");
            tvMessage.setText("确定您要退出登录吗？");
            btnLater.setText("暂不");
            btnRestart.setText("确认");

            final android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(requireContext())
                    .setView(dialogView)
                    .setCancelable(true)
                    .create();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }

            btnLater.setOnClickListener(v -> dialog.dismiss());
            btnRestart.setOnClickListener(v -> {
                dialog.dismiss();
                performLogout();
            });
            dialog.show();
        } catch (Exception e) {
            Log.e(TAG, "showLogoutConfirmDialog failed", e);
        }
    }

    private void performLogout() {
        UserApi.logout(requireContext(), new UserApi.UserInfoCallback() {
            @Override
            public void onSuccess(UserApi.UserInfoResponse response) {
                safeRunOnUiThread(() -> {
                    if (!isFragmentSafe())
                        return;
                    Toast.makeText(requireContext(), response.message != null ? response.message : "退出登录成功",
                            Toast.LENGTH_SHORT).show();
                    Intent intent = new Intent(requireContext(), com.virhuman.testsdk.ui.AuthActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
                    startActivity(intent);
                    requireActivity().finish();
                });
            }

            @Override
            public void onFailure(String errorMessage, Throwable t) {
                safeRunOnUiThread(() -> {
                    if (!isFragmentSafe())
                        return;
                    String fullErrorMessage = "退出登录失败：" + errorMessage;
                    if (t != null && t.getMessage() != null) {
                        fullErrorMessage += "\n错误详情：" + t.getMessage();
                    }
                    Toast.makeText(requireContext(), fullErrorMessage, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void showDeleteConfirmDialog() {
        try {
            if (!isFragmentSafe())
                return;
            View dialogView = getLayoutInflater().inflate(R.layout.dialog_delete_confirm, null);
            android.widget.TextView tvTitle = dialogView.findViewById(R.id.dialog_title);
            android.widget.TextView tvMessage = dialogView.findViewById(R.id.dialog_message);
            android.widget.TextView btnCancel = dialogView.findViewById(R.id.btn_cancel);
            android.widget.TextView btnConfirm = dialogView.findViewById(R.id.btn_confirm);

            if (tvTitle == null || tvMessage == null || btnCancel == null || btnConfirm == null) {
                Log.e(TAG, "showDeleteConfirmDialog: 查找视图失败");
                return;
            }

            tvTitle.setText("提示");
            tvMessage.setText("确定要注销账号吗？此操作不可恢复。请输入注销以确认。");
            btnCancel.setText("取消");
            btnConfirm.setText("确认注销");

            final android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(requireContext())
                    .setView(dialogView)
                    .setCancelable(true)
                    .create();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }

            btnConfirm.setEnabled(true);
            btnConfirm.setAlpha(1.0f);

            btnCancel.setOnClickListener(v -> dialog.dismiss());
            btnConfirm.setOnClickListener(v -> {
                dialog.dismiss();
                performDeleteUser();
            });
            dialog.show();
        } catch (Exception e) {
            Log.e(TAG, "showDeleteConfirmDialog failed", e);
        }
    }

    private void performDeleteUser() {
        if (userData == null || userData.id <= 0) {
            Toast.makeText(requireContext(), "未获取到用户信息，无法注销", Toast.LENGTH_SHORT).show();
            return;
        }
        UserApi.deleteUser(requireContext(), new UserApi.UserInfoCallback() {
            @Override
            public void onSuccess(UserApi.UserInfoResponse response) {
                safeRunOnUiThread(() -> {
                    if (!isFragmentSafe())
                        return;
                    Toast.makeText(requireContext(), response.message != null ? response.message : "账号已注销",
                            Toast.LENGTH_SHORT).show();
                    com.virhuman.testsdk.utils.AuthStore.clear(requireContext());
                    Intent intent = new Intent(requireContext(), com.virhuman.testsdk.ui.AuthActivity.class);
                    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TASK);
                    startActivity(intent);
                    requireActivity().finishAffinity();
                });
            }

            @Override
            public void onFailure(String errorMessage, Throwable t) {
                safeRunOnUiThread(() -> {
                    if (!isFragmentSafe())
                        return;
                    String msg = "注销失败: " + errorMessage;
                    if (t != null && t.getMessage() != null)
                        msg += "\n" + t.getMessage();
                    Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show();
                });
            }
        });
    }

    private void showFontApplyDialog(TextView selectedOption, String label, float previewSizeSp, float scale) {
        if (!isFragmentSafe())
            return;
        try {
            View dialogView = getLayoutInflater().inflate(R.layout.dialog_restart_confirm, null);
            android.widget.TextView tvTitle = dialogView.findViewById(R.id.dialog_title);
            android.widget.TextView tvMessage = dialogView.findViewById(R.id.dialog_message);
            android.widget.TextView btnLater = dialogView.findViewById(R.id.btn_later);
            android.widget.TextView btnRestart = dialogView.findViewById(R.id.btn_restart);

            if (tvTitle == null || tvMessage == null || btnLater == null || btnRestart == null) {
                Log.e(TAG, "showFontApplyDialog: 查找视图失败");
                return;
            }

            tvTitle.setText("切换字体大小");
            tvMessage.setText("确定将字体大小改为\"" + label + "\"吗？\n需要您按下\"应用\"按钮后改变字体大小");

            final android.app.AlertDialog dialog = new android.app.AlertDialog.Builder(requireContext())
                    .setView(dialogView)
                    .setCancelable(true)
                    .create();
            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }

            btnLater.setOnClickListener(v -> {
                dialog.dismiss();
            });

            final float finalScale = scale;
            final float finalPreviewSize = previewSizeSp;
            btnRestart.setOnClickListener(v -> {
                dialog.dismiss();
                setOptionSelected(optionFontStandard, optionFontStandard == selectedOption);
                setOptionSelected(optionFontLarge, optionFontLarge == selectedOption);
                setOptionSelected(optionFontExtra, optionFontExtra == selectedOption);
                setOptionSelected(optionFontHuge, optionFontHuge == selectedOption);
                tvFontPreview.setTextSize(finalPreviewSize);
                tvFontPreview.setText(getString(R.string.profile_font_preview) + " · " + selectedOption.getText());
                com.virhuman.testsdk.utils.FontUtils.setFontScale(requireContext(), finalScale);
                requireActivity().recreate();
            });

            dialog.show();
        } catch (Exception e) {
            Log.e(TAG, "showFontApplyDialog failed", e);
        }
    }

    private void setFontOptionWithoutPrompt(TextView selectedOption, float previewSizeSp, float scale) {
        setOptionSelected(optionFontStandard, optionFontStandard == selectedOption);
        setOptionSelected(optionFontLarge, optionFontLarge == selectedOption);
        setOptionSelected(optionFontExtra, optionFontExtra == selectedOption);
        setOptionSelected(optionFontHuge, optionFontHuge == selectedOption);
        tvFontPreview.setTextSize(previewSizeSp);
        tvFontPreview.setText(getString(R.string.profile_font_preview) + " · " + selectedOption.getText());
    }

    private void setOptionSelected(TextView option, boolean selected) {
        if (option == null)
            return;
        option.setSelected(selected);
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            option.setTextColor(selected ? requireContext().getColor(android.R.color.white)
                    : requireContext().getColor(R.color.profile_text_title));
        }
    }

    private void showEditProfileDialog() {
        try {
            if (!isFragmentSafe())
                return;
            View dialogView = getLayoutInflater().inflate(R.layout.dialog_edit_profile, null);

            ImageButton btnCloseDialog = dialogView.findViewById(R.id.btn_close_dialog);
            imgDialogAvatar = dialogView.findViewById(R.id.img_dialog_avatar);
            ImageButton btnEditAvatar = dialogView.findViewById(R.id.btn_edit_avatar);
            EditText etNickname = dialogView.findViewById(R.id.et_nickname);
            EditText etRealName = dialogView.findViewById(R.id.et_real_name);
            EditText etBirthday = dialogView.findViewById(R.id.et_birthday);
            EditText etPhone = dialogView.findViewById(R.id.et_phone);
            EditText etPassword = dialogView.findViewById(R.id.et_password);
            View btnSaveChanges = dialogView.findViewById(R.id.btn_save_changes);

            if (btnCloseDialog == null || imgDialogAvatar == null || btnEditAvatar == null
                    || etNickname == null || etRealName == null || etBirthday == null
                    || etPhone == null || etPassword == null || btnSaveChanges == null) {
                Log.e(TAG, "showEditProfileDialog: 查找视图失败");
                return;
            }

            if (userData != null) {
                etNickname.setText(userData.username != null ? userData.username : "");
                etRealName.setText(userData.realname != null ? userData.realname : "");

                String birthday = "";
                etBirthday.setText(birthday);

                String phone = userData.phone != null ? userData.phone : "";
                if (phone.length() == 11) {
                    phone = phone.substring(0, 3) + "****" + phone.substring(7);
                }
                etPhone.setText(phone);

                try {
                    String avatarUrl = userData.avatar;
                    if (avatarUrl != null && !avatarUrl.trim().isEmpty()) {
                        Glide.with(this)
                                .load(avatarUrl)
                                .apply(new RequestOptions().placeholder(R.drawable.ic_profile_avatar_placeholder)
                                        .error(R.drawable.ic_profile_avatar_placeholder).circleCrop())
                                .into(imgDialogAvatar);
                    } else {
                        imgDialogAvatar.setImageResource(R.drawable.ic_profile_avatar_placeholder);
                    }
                } catch (Exception ignored) {
                }
            } else {
                etNickname.setText(tvUserName.getText());
                etRealName.setText("张建国");
                etBirthday.setText("1955/06/15");
                etPhone.setText("138****8888");
            }

            AlertDialog dialog = new AlertDialog.Builder(requireContext())
                    .setView(dialogView)
                    .setCancelable(false)
                    .create();

            currentEditDialog = dialog;

            if (dialog.getWindow() != null) {
                dialog.getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            }

            btnCloseDialog.setOnClickListener(v -> {
                dialog.dismiss();
                imgDialogAvatar = null;
                currentEditDialog = null;
            });

            btnEditAvatar.setOnClickListener(v -> showImageChoiceDialog());
            imgDialogAvatar.setOnClickListener(v -> showImageChoiceDialog());

            etBirthday.setOnClickListener(v -> {
                String currentBirthday = etBirthday.getText().toString();
                int year = 1990;
                int month = 1;
                int day = 1;

                if (!currentBirthday.isEmpty() && currentBirthday.contains("/")) {
                    String[] parts = currentBirthday.split("/");
                    if (parts.length == 3) {
                        try {
                            year = Integer.parseInt(parts[0]);
                            month = Integer.parseInt(parts[1]);
                            day = Integer.parseInt(parts[2]);
                        } catch (NumberFormatException e) {
                            year = 1990;
                            month = 1;
                            day = 1;
                        }
                    }
                }

                com.virhuman.testsdk.ui.CustomDatePickerDialog datePickerDialog = new com.virhuman.testsdk.ui.CustomDatePickerDialog(
                        requireContext());
                datePickerDialog.setDate(year, month, day);
                datePickerDialog.setOnDateSelectedListener(
                        new com.virhuman.testsdk.ui.CustomDatePickerDialog.OnDateSelectedListener() {
                            @Override
                            public void onDateSelected(int selectedYear, int selectedMonth, int selectedDay) {
                                String formattedDate = String.format("%04d/%02d/%02d",
                                        selectedYear, selectedMonth, selectedDay);
                                etBirthday.setText(formattedDate);
                            }

                            @Override
                            public void onClear() {
                                etBirthday.setText("");
                            }
                        });

                datePickerDialog.show();
            });

            btnSaveChanges.setOnClickListener(v -> {
                String updatedNickname = etNickname.getText().toString().trim();
                String updatedRealName = etRealName.getText().toString().trim();

                if (updatedRealName.isEmpty()) {
                    Toast.makeText(requireContext(), "请输入真实姓名", Toast.LENGTH_SHORT).show();
                    return;
                }

                if (userData == null || userData.id <= 0) {
                    Toast.makeText(requireContext(), "用户信息异常，请重新登录", Toast.LENGTH_SHORT).show();
                    return;
                }

                UserApi.UpdateUserRequest request = new UserApi.UpdateUserRequest();
                request.realname = updatedRealName;

                if (pendingAvatarFile != null) {
                    UserApi.updateUserWithAvatar(requireContext(), request, pendingAvatarFile,
                            new UserApi.UserInfoCallback() {

                                @Override
                                public void onSuccess(UserApi.UserInfoResponse response) {
                                    safeRunOnUiThread(() -> {
                                        if (!isFragmentSafe())
                                            return;
                                        tvUserName.setText(updatedNickname);
                                        userData.username = updatedNickname;
                                        userData.realname = updatedRealName;
                                        Toast.makeText(requireContext(),
                                                response.message != null ? response.message : "个人信息与头像已更新",
                                                Toast.LENGTH_SHORT).show();
                                        pendingAvatarFile = null;
                                        dialog.dismiss();
                                        fetchUserInfo();
                                        try {
                                            android.content.Intent b = new android.content.Intent(
                                                    "com.virhuman.USER_PROFILE_UPDATED");
                                            requireContext().sendBroadcast(b);
                                        } catch (Exception ignored) {
                                        }
                                    });
                                }

                                @Override
                                public void onFailure(String errorMessage, Throwable t) {
                                    safeRunOnUiThread(() -> {
                                        if (!isFragmentSafe())
                                            return;
                                        String fullErrorMessage = "上传失败: " + errorMessage;
                                        if (t != null && t.getMessage() != null)
                                            fullErrorMessage += "\n" + t.getMessage();
                                        Toast.makeText(requireContext(), fullErrorMessage, Toast.LENGTH_LONG).show();
                                    });
                                }
                            });
                } else {
                    UserApi.updateUserInfo(requireContext(), request, new UserApi.UserInfoCallback() {
                        @Override
                        public void onSuccess(UserApi.UserInfoResponse response) {
                            safeRunOnUiThread(() -> {
                                if (!isFragmentSafe())
                                    return;
                                tvUserName.setText(updatedNickname);

                                userData.username = updatedNickname;
                                userData.realname = updatedRealName;

                                Toast.makeText(requireContext(), "个人信息已更新", Toast.LENGTH_SHORT).show();

                                dialog.dismiss();
                                imgDialogAvatar = null;
                                currentEditDialog = null;
                                try {
                                    android.content.Intent b = new android.content.Intent(
                                            "com.virhuman.USER_PROFILE_UPDATED");
                                    requireContext().sendBroadcast(b);
                                } catch (Exception ignored) {
                                }
                            });
                        }

                        @Override
                        public void onFailure(String errorMessage, Throwable t) {
                            safeRunOnUiThread(() -> {
                                if (!isFragmentSafe())
                                    return;
                                String fullErrorMessage = "更新失败: " + errorMessage;
                                if (t != null && t.getMessage() != null) {
                                    fullErrorMessage += "\n错误详情: " + t.getMessage();
                                }
                                Toast.makeText(requireContext(), fullErrorMessage, Toast.LENGTH_LONG).show();
                            });
                        }
                    });
                }

            });

            dialog.show();
        } catch (Exception e) {
            Log.e(TAG, "showEditProfileDialog failed", e);
        }
    }

    private void showImageChoiceDialog() {
        if (currentEditDialog == null || !currentEditDialog.isShowing()) {
            Toast.makeText(requireContext(), "编辑对话框已关闭，请重新打开", Toast.LENGTH_SHORT).show();
            return;
        }

        String[] items = new String[] { "拍照", "从相册选择" };
        new AlertDialog.Builder(requireContext())
                .setItems(items, (dialog, which) -> {
                    if (which == 0) {
                        if (ContextCompat.checkSelfPermission(requireContext(),
                                Manifest.permission.CAMERA) != PackageManager.PERMISSION_GRANTED) {
                            ActivityCompat.requestPermissions(requireActivity(),
                                    new String[] { Manifest.permission.CAMERA },
                                    REQ_PERM_CAMERA);
                        } else {
                            startCamera();
                        }
                    } else {
                        String storagePerm = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU
                                ? Manifest.permission.READ_MEDIA_IMAGES
                                : Manifest.permission.READ_EXTERNAL_STORAGE;
                        if (ContextCompat.checkSelfPermission(requireContext(),
                                storagePerm) != PackageManager.PERMISSION_GRANTED) {
                            ActivityCompat.requestPermissions(requireActivity(),
                                    new String[] { storagePerm }, REQ_PERM_READ);
                        } else {
                            startPick();
                        }
                    }
                })
                .show();
    }

    private void startCamera() {
        try {
            Intent takePic = new Intent(MediaStore.ACTION_IMAGE_CAPTURE);
            startActivityForResult(takePic, REQ_CAMERA);
        } catch (Exception e) {
            Log.e(TAG, "startCamera failed", e);
            Toast.makeText(requireContext(), "无法启动相机: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    private void startPick() {
        try {
            Intent pick = new Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI);
            pick.setType("image/*");
            startActivityForResult(pick, REQ_PICK);
        } catch (Exception e) {
            Log.e(TAG, "startPick failed", e);
            Toast.makeText(requireContext(), "无法打开相册: " + e.getMessage(), Toast.LENGTH_SHORT).show();
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_PERM_CAMERA) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startCamera();
            } else {
                Toast.makeText(requireContext(), "相机权限被拒绝", Toast.LENGTH_SHORT).show();
            }
        } else if (requestCode == REQ_PERM_READ) {
            if (grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED) {
                startPick();
            } else {
                Toast.makeText(requireContext(), "存储权限被拒绝", Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        try {
            if (resultCode != android.app.Activity.RESULT_OK)
                return;
            if (requestCode == REQ_CAMERA) {
                Bundle extras = data != null ? data.getExtras() : null;
                Bitmap bmp = extras != null ? (Bitmap) extras.get("data") : null;
                if (bmp != null) {
                    java.io.File f = new java.io.File(requireContext().getCacheDir(), "avatar_camera.jpg");
                    try (FileOutputStream out = new FileOutputStream(f)) {
                        bmp.compress(Bitmap.CompressFormat.JPEG, 90, out);
                        out.flush();
                    }
                    pendingAvatarFile = f;
                    View rootView = getView();
                    ImageView headerAvatar = rootView != null ? rootView.findViewById(R.id.img_avatar) : null;

                    if (imgDialogAvatar != null && imgDialogAvatar.getWindowToken() != null) {
                        Glide.with(this)
                                .load(f)
                                .circleCrop()
                                .skipMemoryCache(true)
                                .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.NONE)
                                .into(imgDialogAvatar);
                        Log.i(TAG, "Successfully updated dialog avatar for camera");
                    } else {
                        Log.w(TAG, "imgDialogAvatar is null or detached, cannot update dialog avatar for camera");
                        if (currentEditDialog != null && currentEditDialog.isShowing()) {
                            View dialogView = currentEditDialog.findViewById(android.R.id.content);
                            if (dialogView != null) {
                                ImageView tempAvatar = dialogView.findViewById(R.id.img_dialog_avatar);
                                if (tempAvatar != null && tempAvatar.getWindowToken() != null) {
                                    Glide.with(this)
                                            .load(f)
                                            .circleCrop()
                                            .skipMemoryCache(true)
                                            .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.NONE)
                                            .into(tempAvatar);
                                    Log.i(TAG, "Successfully updated dialog avatar using fallback method");
                                }
                            }
                        }
                    }

                    if (headerAvatar != null) {
                        Glide.with(this)
                                .load(f)
                                .circleCrop()
                                .skipMemoryCache(true)
                                .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.NONE)
                                .into(headerAvatar);
                    }
                } else {
                    Log.w(TAG, "Bitmap from camera is null");
                }
            } else if (requestCode == REQ_PICK) {
                Uri selectedImage = data != null ? data.getData() : null;
                if (selectedImage != null) {
                    java.io.File f = new java.io.File(requireContext().getCacheDir(), "avatar_pick.jpg");
                    try (InputStream is = requireContext().getContentResolver().openInputStream(selectedImage);
                            OutputStream os = new FileOutputStream(f)) {
                        byte[] buffer = new byte[8192];
                        int bytesRead;
                        while ((bytesRead = is.read(buffer)) != -1) {
                            os.write(buffer, 0, bytesRead);
                        }
                    }
                    pendingAvatarFile = f;
                    View rootView = getView();
                    ImageView headerAvatar = rootView != null ? rootView.findViewById(R.id.img_avatar) : null;

                    if (imgDialogAvatar != null && imgDialogAvatar.getWindowToken() != null) {
                        Glide.with(this)
                                .load(f)
                                .circleCrop()
                                .skipMemoryCache(true)
                                .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.NONE)
                                .into(imgDialogAvatar);
                        Log.i(TAG, "Successfully updated dialog avatar from gallery");
                    } else {
                        Log.w(TAG, "imgDialogAvatar is null or detached, cannot update dialog avatar from gallery");
                        if (currentEditDialog != null && currentEditDialog.isShowing()) {
                            View dialogView = currentEditDialog.findViewById(android.R.id.content);
                            if (dialogView != null) {
                                ImageView tempAvatar = dialogView.findViewById(R.id.img_dialog_avatar);
                                if (tempAvatar != null && tempAvatar.getWindowToken() != null) {
                                    Glide.with(this)
                                            .load(f)
                                            .circleCrop()
                                            .skipMemoryCache(true)
                                            .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.NONE)
                                            .into(tempAvatar);
                                    Log.i(TAG, "Successfully updated dialog avatar using fallback method");
                                }
                            }
                        }
                    }

                    if (headerAvatar != null) {
                        Glide.with(this)
                                .load(f)
                                .circleCrop()
                                .skipMemoryCache(true)
                                .diskCacheStrategy(com.bumptech.glide.load.engine.DiskCacheStrategy.NONE)
                                .into(headerAvatar);
                    }
                }
            }
        } catch (Exception e) {
            Log.e(TAG, "onActivityResult failed", e);
            if (isFragmentSafe()) {
                Toast.makeText(requireContext(), "处理图片失败: " + e.getMessage(), Toast.LENGTH_SHORT).show();
            }
        }
    }

    @Override
    public void onStop() {
        super.onStop();
    }

    @Override
    public void onDestroyView() {
        super.onDestroyView();
        try {
            if (currentEditDialog != null) {
                currentEditDialog.dismiss();
                currentEditDialog = null;
            }
            imgDialogAvatar = null;
            pendingAvatarFile = null;
        } catch (Exception ignored) {
        }
    }

    private void fetchBindCode(TextView tvBindCode, TextView tvExpireTime) {
        if (!isFragmentSafe()) return;

        DeviceApi.generateBindCode(requireContext(), new DeviceApi.GenerateBindCodeCallback() {
            @Override
            public void onSuccess(DeviceApi.GenerateBindCodeResponse response) {
                safeRunOnUiThread(() -> {
                    if (!isFragmentSafe()) return;
                    if (response != null && response.data != null) {
                        if (tvBindCode != null && response.data.bindCode != null) {
                            tvBindCode.setText(response.data.bindCode);
                        }
                        if (tvExpireTime != null && response.data.expireAt != null) {
                            long expireAtValue = response.data.expireAt;
                            Log.d(TAG, "fetchBindCode: expireAt raw value = " + expireAtValue);
                            java.util.Date expireDate = new java.util.Date(expireAtValue);
                            java.text.SimpleDateFormat sdf = new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm:ss", java.util.Locale.getDefault());
                            String expireTimeStr = sdf.format(expireDate);
                            tvExpireTime.setText("绑定码有效期至: " + expireTimeStr);
                        }
                        if (response.data.bindCode != null) {
                            AuthStore.saveBindCode(requireContext(), response.data.bindCode);
                        }
                    } else {
                        Toast.makeText(requireContext(), "获取绑定码失败", Toast.LENGTH_SHORT).show();
                    }
                });
            }

            @Override
            public void onFailure(String errorMessage, Throwable t) {
                safeRunOnUiThread(() -> {
                    if (!isFragmentSafe()) return;
                    Log.e(TAG, "获取绑定码失败: " + errorMessage, t);
                    Toast.makeText(requireContext(), "获取绑定码失败: " + errorMessage, Toast.LENGTH_SHORT).show();
                });
            }
        });
    }
}