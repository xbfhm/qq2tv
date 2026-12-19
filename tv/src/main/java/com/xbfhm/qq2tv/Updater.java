package com.xbfhm.qq2tv;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.io.File;
import java.io.FileOutputStream;

/** 内置更新：从桥接服务 /tv/update 查版本，从 /tv/apk 下载安装。 */
public final class Updater {

    public interface Cb {
        void done(String version, int code, String err);
    }

    private Updater() {
    }

    public static int currentCode(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionCode;
        } catch (Throwable t) {
            return 0;
        }
    }

    public static String currentVersion(Context c) {
        try {
            PackageInfo pi = c.getPackageManager().getPackageInfo(c.getPackageName(), 0);
            return pi.versionName;
        } catch (Throwable t) {
            return "";
        }
    }

    public static void check(final Context ctx, final Cb cb) {
        new Thread(new Runnable() {
            @Override
            public void run() {
                String ver = "";
                int code = 0;
                String err = null;
                try {
                    String resp = Net.get(ctx, "/tv/update", 15000);
                    JSONObject o = new JSONObject(resp);
                    JSONObject l = o.optJSONObject("latest");
                    if (l != null) {
                        ver = l.optString("version", "");
                        code = l.optInt("code", 0);
                    }
                    if (code <= 0) err = "服务器没给出新版本信息";
                } catch (Throwable t) {
                    err = t.toString();
                }
                cb.done(ver, code, err);
            }
        }, "qq2tv-update-check").start();
    }

    public static void checkAndPrompt(final Activity act, final boolean manual) {
        if (!Net.isServerMode(act)) {
            if (manual) Toast.makeText(act, "未连接服务器（先长按 OK 设置）", Toast.LENGTH_SHORT).show();
            return;
        }
        if (manual) Toast.makeText(act, "正在检查更新…", Toast.LENGTH_SHORT).show();
        final Handler ui = new Handler(Looper.getMainLooper());
        check(act, new Cb() {
            @Override
            public void done(final String ver, final int code, final String err) {
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (err != null) {
                            if (manual) Toast.makeText(act, "检查更新失败：" + err, Toast.LENGTH_LONG).show();
                            return;
                        }
                        if (code <= currentCode(act)) {
                            if (manual) Toast.makeText(act, "已是最新版本 " + currentVersion(act), Toast.LENGTH_SHORT).show();
                            return;
                        }
                        new AlertDialog.Builder(act)
                                .setTitle("发现新版本 " + ver)
                                .setMessage("当前版本 " + currentVersion(act) + "，是否现在更新？")
                                .setPositiveButton("立即更新", new DialogInterface.OnClickListener() {
                                    @Override
                                    public void onClick(DialogInterface d, int w) {
                                        download(act, ui);
                                    }
                                })
                                .setNegativeButton("稍后", null)
                                .show();
                    }
                });
            }
        });
    }

    public static void download(final Activity act, final Handler ui) {
        Toast.makeText(act, "开始下载更新…", Toast.LENGTH_SHORT).show();
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    byte[] data = Net.getBytesUrl(Net.url(act, "/tv/apk"), 120000);
                    final File f = new File(act.getCacheDir(), "update.apk");
                    FileOutputStream fo = new FileOutputStream(f);
                    fo.write(data);
                    fo.close();
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            try {
                                Intent i = new Intent(Intent.ACTION_VIEW);
                                i.setDataAndType(Uri.fromFile(f), "application/vnd.android.package-archive");
                                i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                                act.startActivity(i);
                                Toast.makeText(act, "下载完成，请在安装界面点「安装」", Toast.LENGTH_LONG).show();
                            } catch (Throwable t) {
                                Toast.makeText(act, "打开安装器失败：" + t, Toast.LENGTH_LONG).show();
                            }
                        }
                    });
                } catch (Throwable t) {
                    final String e = t.toString();
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            Toast.makeText(act, "下载失败：" + e, Toast.LENGTH_LONG).show();
                        }
                    });
                }
            }
        }, "qq2tv-update-dl").start();
    }
}
