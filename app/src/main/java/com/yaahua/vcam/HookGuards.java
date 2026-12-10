package com.yaahua.vcam;

import android.os.Environment;
import android.content.Context;
import android.os.ParcelFileDescriptor;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;

public class HookGuards {
    private HookGuards() {}

    private static ConfigManager configManager;
    private static volatile boolean configDirty = true;
    // Context belongs to the hooked target process (e.g. Zalo), not the VCam UI process.
    private static volatile Context targetContext;
    private static volatile String cachedVideoKey;

    public static void setConfigManager(ConfigManager cm) {
        configManager = cm;
        configDirty = false;
    }

    /** 标记配置已过期，下次 getConfig() 强制重载 */
    public static void invalidateConfig() {
        configDirty = true;
    }

    /** 确保 ConfigManager 持有有效的 Context（用于 Provider 跨进程读配置）。 */
    public static void ensureConfigHasContext(android.content.Context context) {
        if (context == null) {
            LogUtil.log("【DIAG】ensureConfigHasContext → context 为null, 跳过");
            return;
        }
        LogUtil.log("【DIAG】ensureConfigHasContext → 注入context: " + context.getPackageName());
        targetContext = context.getApplicationContext();
        if (configManager == null) {
            configManager = new ConfigManager(false);
            LogUtil.log("【DIAG】ensureConfigHasContext → 新建 ConfigManager");
        }
        configManager.setSkipProviderReload(false);
        configManager.setContext(context);
        LogUtil.log("【DIAG】ensureConfigHasContext → 完成, configManager已就绪");
    }

    private static long configFileLastModified = 0;

    private static final String[] VIDEO_EXTENSIONS = { ".mp4", ".mov", ".avi", ".mkv" };

    public static ConfigManager getConfig() {
        if (configManager == null) {
            LogUtil.log("【DIAG】HookGuards.getConfig → 首次创建");
            configManager = new ConfigManager(false);
            configManager.reload();
            configFileLastModified = getConfigFileMtime();
            configDirty = false;
        } else if (configDirty) {
            LogUtil.log("【DIAG】HookGuards.getConfig → configDirty, forceReload");
            configManager.forceReload();
            configFileLastModified = getConfigFileMtime();
            configDirty = false;
        } else {
            long currentMtime = getConfigFileMtime();
            if (currentMtime > configFileLastModified) {
                LogUtil.log("【DIAG】HookGuards.getConfig → mtime变更, forceReload");
                configManager.forceReload();
                configFileLastModified = currentMtime;
            }
        }
        return configManager;
    }

    private static long getConfigFileMtime() {
        try {
            File f = new File(ConfigManager.DEFAULT_CONFIG_DIR, ConfigManager.CONFIG_FILE_NAME);
            return f.lastModified();
        } catch (Exception e) {
            return 0;
        }
    }


    /**
     * Materialize the selected video inside the hooked target application's private cache.
     * The source is opened through the exported ContentProvider, never by its shared-storage path.
     */
    private static synchronized File materializeVideoInTargetCache(String selectedName) {
        Context context = targetContext;
        if (context == null) return null;
        String name = (selectedName == null || selectedName.trim().isEmpty())
                ? "virtual.mp4" : new File(selectedName).getName();
        String ext = name.contains(".") ? name.substring(name.lastIndexOf('.')) : ".mp4";
        File dir = new File(context.getCacheDir(), "vcam-media");
        if (!dir.exists() && !dir.mkdirs()) {
            LogUtil.log("【VCAM】无法创建目标进程缓存目录: " + dir);
            return null;
        }
        File cached = new File(dir, "selected-video" + ext);
        String key = name + ":" + cached.getAbsolutePath();
        if (cached.isFile() && cached.length() > 0 && key.equals(cachedVideoKey)) return cached;

        File temporary = new File(dir, cached.getName() + ".part");
        try (ParcelFileDescriptor pfd = context.getContentResolver()
                     .openFileDescriptor(IpcContract.URI_VIDEO, "r");
             FileInputStream input = new FileInputStream(pfd.getFileDescriptor());
             FileOutputStream output = new FileOutputStream(temporary)) {
            byte[] buffer = new byte[1024 * 1024];
            int count;
            while ((count = input.read(buffer)) != -1) output.write(buffer, 0, count);
            output.flush();
            output.getFD().sync();
            if (temporary.length() <= 0) throw new IOException("Provider returned an empty video");
            if (cached.exists() && !cached.delete()) throw new IOException("Cannot replace cached video");
            if (!temporary.renameTo(cached)) throw new IOException("Cannot finalize private video cache");
            cached.setReadable(true, true);
            cachedVideoKey = key;
            LogUtil.log("【VCAM】视频已复制到目标进程私有缓存: " + cached + " (" + cached.length() + " bytes)");
            return cached;
        } catch (Exception e) {
            temporary.delete();
            LogUtil.log("【VCAM】通过 ContentResolver 缓存视频失败: " + e);
            return null;
        }
    }

    public static File getVideoFile() {
        ConfigManager config = getConfig();
        String selectedName = config.getString(ConfigManager.KEY_SELECTED_VIDEO, null);

        File privateCopy = materializeVideoInTargetCache(selectedName);
        if (privateCopy != null && privateCopy.isFile()) return privateCopy;

        Context context = targetContext;
        if (context != null) {
            String name = (selectedName == null || selectedName.trim().isEmpty())
                    ? "virtual.mp4" : new File(selectedName).getName();
            String ext = name.contains(".") ? name.substring(name.lastIndexOf('.')) : ".mp4";
            File unavailable = new File(new File(context.getCacheDir(), "vcam-media"), "selected-video" + ext);
            LogUtil.log("【VCAM】拒绝回退到共享存储路径；私有缓存不可用: " + unavailable);
            return unavailable;
        }
        File dir = new File(SharedState.video_path);
        if (selectedName != null && !selectedName.isEmpty()) {
            // 统一用 Camera1 目录 + 文件名
            String name = selectedName.contains("/") ? new File(selectedName).getName() : selectedName;
            File selected = new File(dir, name);
            LogUtil.log("【DIAG】getVideoFile → 尝试: " + selected.getAbsolutePath());
            try {
                if (selected.exists() && !selected.isDirectory()) {
                    LogUtil.log("【DIAG】getVideoFile → 命中: " + selected.getName());
                    return selected;
                }
                LogUtil.log("【DIAG】getVideoFile → 不存在: " + selected.getAbsolutePath());
            } catch (SecurityException e) {
                LogUtil.log("【DIAG】getVideoFile → SecurityException, 信任路径: " + e);
                return selected;
            }
        } else {
            LogUtil.log("【DIAG】getVideoFile → selectedName 为空, 走fallback");
        }
        // 回退：目录中任意视频（支持四种格式）
        try {
            File[] files = dir.listFiles((d, name) -> {
                String lower = name.toLowerCase();
                for (String ext : VIDEO_EXTENSIONS) {
                    if (lower.endsWith(ext)) return true;
                }
                return false;
            });
            if (files != null && files.length > 0) {
                LogUtil.log("【DIAG】getVideoFile → fallback 找到 " + files.length + " 个视频, 取第一个: " + files[0].getName());
                return files[0];
            }
            LogUtil.log("【DIAG】getVideoFile → fallback listFiles 返回空");
        } catch (SecurityException e) {
            LogUtil.log("【DIAG】getVideoFile → fallback listFiles 抛异常: " + e);
        }
        LogUtil.log("【DIAG】getVideoFile → 最终回退到 virtual.mp4");
        return new File(dir, "virtual.mp4");
    }

    /** JSON 配置优先，无 JSON 时回退到文件标记。 */
    public static boolean isDisabled() {
        ConfigManager config = getConfig();
        if (config.getBoolean(ConfigManager.KEY_DISABLE_MODULE, false)) return true;
        File controlFile = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/disable.jpg");
        return controlFile.exists();
    }

    /** JSON 配置优先，无 JSON 时回退到文件标记。 */
    public static boolean shouldShowToast() {
        ConfigManager config = getConfig();
        if (config.getBoolean(ConfigManager.KEY_DISABLE_TOAST, false)) return false;
        File toastControl = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/no_toast.jpg");
        return !toastControl.exists();
    }

    /** JSON 配置优先，无 JSON 时回退到文件标记。 */
    public static boolean shouldPlaySound() {
        ConfigManager config = getConfig();
        if (config.getBoolean(ConfigManager.KEY_PLAY_VIDEO_SOUND, false)) return true;
        File sfile = new File(Environment.getExternalStorageDirectory().getPath() + "/DCIM/Camera1/no-silent.jpg");
        return sfile.exists();
    }
}