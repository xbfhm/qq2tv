package com.xbfhm.qq2tv;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ImageView;
import android.widget.ListView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;

/** QQ 空间动态（好友动态流）。 */
public class QzoneActivity extends Activity {

    private static class Feed {
        String tid, uin, nick, content, images;
        long time;
        int like, comments;
        boolean liked;
    }

    private final List<Feed> feeds = new ArrayList<Feed>();
    private ListView list;
    private TextView status;
    private FeedAdapter adapter;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private int selected = 0;
    private String kind = "friend";
    private final SimpleDateFormat fmt = new SimpleDateFormat("MM-dd HH:mm", Locale.getDefault());

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_qzone);
        list = (ListView) findViewById(R.id.qzList);
        status = (TextView) findViewById(R.id.qzStatus);
        adapter = new FeedAdapter();
        list.setAdapter(adapter);
        list.setItemsCanFocus(false);
        load();
    }

    private void load() {
        status.setText("加载中…");
        TextView title = (TextView) findViewById(R.id.qzTitle);
        if (title != null) title.setText("mine".equals(kind) ? "我的动态" : "好友动态");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String resp = Net.get(QzoneActivity.this, "/tv/qzone?kind=" + kind, 30000);
                    JSONObject o = new JSONObject(resp);
                    JSONArray arr = o.optJSONArray("feeds");
                    final List<Feed> out = new ArrayList<Feed>();
                    if (arr != null) {
                        for (int i = 0; i < arr.length(); i++) {
                            JSONObject x = arr.optJSONObject(i);
                            if (x == null) continue;
                            Feed f = new Feed();
                            f.tid = x.optString("tid", "");
                            f.uin = x.optString("uin", "");
                            f.nick = x.optString("nick", "");
                            f.content = x.optString("content", "");
                            f.time = x.optLong("time", 0) * 1000L;
                            f.like = x.optInt("like", 0);
                            f.comments = x.optInt("comments", 0);
                            JSONArray im = x.optJSONArray("images");
                            StringBuilder sb = new StringBuilder();
                            if (im != null) {
                                for (int j = 0; j < im.length(); j++) {
                                    String s = im.optString(j, "");
                                    if (s.isEmpty()) continue;
                                    if (sb.length() > 0) sb.append(",");
                                    sb.append(s);
                                }
                            }
                            f.images = sb.toString();
                            out.add(f);
                        }
                    }
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            feeds.clear();
                            feeds.addAll(out);
                            adapter.notifyDataSetChanged();
                            status.setText(feeds.isEmpty() ? "暂时没有动态" : ("加载 " + feeds.size() + " 条动态 · 菜单键操作(赞/评论/刷新) · 左右键切换"));
                        }
                    });
                } catch (Throwable t) {
                    final String err = t.toString();
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            status.setText("加载失败：" + err + "（菜单键重试）");
                        }
                    });
                }
            }
        }, "qq2tv-qzone").start();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN) return super.dispatchKeyEvent(e);
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_BACK) {
            finish();
            return true;
        }
        if (k == KeyEvent.KEYCODE_MENU) {
            if (feeds.isEmpty()) {
                load();
            } else {
                showActions(feeds.get(selected));
            }
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_LEFT || k == KeyEvent.KEYCODE_DPAD_RIGHT) {
            kind = "friend".equals(kind) ? "mine" : "friend";
            selected = 0;
            load();
            return true;
        }
        if (feeds.isEmpty()) return true;
        if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
            move(1);
        } else if (k == KeyEvent.KEYCODE_DPAD_UP) {
            move(-1);
        } else if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) {
            if (e.getRepeatCount() > 0) {
                toggleLike(feeds.get(selected));
                return true;
            }
            Feed f = feeds.get(selected);
            if (f.images != null && !f.images.isEmpty()) {
                Intent i = new Intent(this, ImageViewActivity.class);
                i.putExtra("images", f.images);
                startActivity(i);
            }
        }
        return true;
    }

    private void showActions(final Feed f) {
        final java.util.List<String> acts = new java.util.ArrayList<String>();
        if (f.images != null && !f.images.isEmpty()) acts.add("看大图");
        acts.add(f.liked ? "取消赞" : "点赞");
        acts.add("评论");
        acts.add("刷新列表");
        acts.add("切换 好友/我的");
        new android.app.AlertDialog.Builder(this)
                .setTitle(f.nick)
                .setItems(acts.toArray(new String[0]), new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int which) {
                        String a = acts.get(which);
                        if (a.equals("看大图")) {
                            Intent i = new Intent(QzoneActivity.this, ImageViewActivity.class);
                            i.putExtra("images", f.images);
                            startActivity(i);
                        } else if (a.startsWith("点赞") || a.startsWith("取消赞")) {
                            toggleLike(f);
                        } else if (a.equals("评论")) {
                            showCommentDialog(f);
                        } else if (a.equals("刷新列表")) {
                            load();
                        } else {
                            kind = "friend".equals(kind) ? "mine" : "friend";
                            selected = 0;
                            load();
                        }
                    }
                })
                .show();
    }

    private void toggleLike(final Feed f) {
        if (f.tid == null || f.tid.isEmpty() || f.uin == null || f.uin.isEmpty()) {
            android.widget.Toast.makeText(this, "这条动态不支持点赞（缺少 tid）", android.widget.Toast.LENGTH_SHORT).show();
            return;
        }
        final boolean enable = !f.liked;
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                String err = null;
                try {
                    JSONObject o = new JSONObject();
                    o.put("tid", f.tid);
                    o.put("uin", f.uin);
                    o.put("enable", enable);
                    String resp = Net.postJson(QzoneActivity.this, "/tv/qzone/like", o);
                    JSONObject r = new JSONObject(resp);
                    ok = r.optBoolean("ok", false);
                    if (!ok) err = r.optString("err", "失败");
                } catch (Throwable t) {
                    err = t.toString();
                }
                final boolean fok = ok;
                final String ferr = err;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        if (fok) {
                            f.liked = enable;
                            f.like = Math.max(0, f.like + (enable ? 1 : -1));
                            adapter.notifyDataSetChanged();
                            android.widget.Toast.makeText(QzoneActivity.this, enable ? "已点赞" : "已取消赞", android.widget.Toast.LENGTH_SHORT).show();
                        } else {
                            android.widget.Toast.makeText(QzoneActivity.this, "点赞失败：" + ferr, android.widget.Toast.LENGTH_LONG).show();
                        }
                    }
                });
            }
        }, "qq2tv-qz-like").start();
    }

    private void showCommentDialog(final Feed f) {
        final android.widget.EditText et = new android.widget.EditText(this);
        et.setHint("输入评论内容");
        et.setSingleLine(false);
        new android.app.AlertDialog.Builder(this)
                .setTitle("评论 " + f.nick)
                .setView(et)
                .setPositiveButton("发送", new android.content.DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(android.content.DialogInterface d, int w) {
                        postComment(f, et.getText() == null ? "" : et.getText().toString().trim());
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void postComment(final Feed f, final String text) {
        if (text.isEmpty()) return;
        new Thread(new Runnable() {
            @Override
            public void run() {
                boolean ok = false;
                String err = null;
                try {
                    JSONObject o = new JSONObject();
                    o.put("tid", f.tid);
                    o.put("uin", f.uin);
                    o.put("text", text);
                    String resp = Net.postJson(QzoneActivity.this, "/tv/qzone/comment", o);
                    JSONObject r = new JSONObject(resp);
                    ok = r.optBoolean("ok", false);
                    if (!ok) err = r.optString("err", "失败");
                } catch (Throwable t) {
                    err = t.toString();
                }
                final boolean fok = ok;
                final String ferr = err;
                ui.post(new Runnable() {
                    @Override
                    public void run() {
                        android.widget.Toast.makeText(QzoneActivity.this, fok ? "评论已发送" : ("评论失败：" + ferr), android.widget.Toast.LENGTH_LONG).show();
                        if (fok) {
                            f.comments++;
                            adapter.notifyDataSetChanged();
                        }
                    }
                });
            }
        }, "qq2tv-qz-comment").start();
    }

    private void move(int d) {
        selected += d;
        if (selected < 0) selected = 0;
        if (selected > feeds.size() - 1) selected = feeds.size() - 1;
        adapter.notifyDataSetChanged();
        list.setSelection(selected);
    }

    private class FeedAdapter extends BaseAdapter {
        @Override
        public int getCount() {
            return feeds.size();
        }

        @Override
        public Object getItem(int p) {
            return feeds.get(p);
        }

        @Override
        public long getItemId(int p) {
            return p;
        }

        @Override
        public View getView(int pos, View convert, ViewGroup parent) {
            View v = convert;
            if (v == null) {
                v = LayoutInflater.from(QzoneActivity.this).inflate(R.layout.item_qzone, parent, false);
            }
            final Feed f = feeds.get(pos);
            ImageView av = (ImageView) v.findViewById(R.id.qzAvatar);
            TextView nick = (TextView) v.findViewById(R.id.qzNick);
            TextView time = (TextView) v.findViewById(R.id.qzTime);
            TextView content = (TextView) v.findViewById(R.id.qzContent);
            ImageView img = (ImageView) v.findViewById(R.id.qzImage);
            TextView meta = (TextView) v.findViewById(R.id.qzMeta);

            nick.setText(f.nick);
            time.setText(fmt.format(new Date(f.time)));
            content.setText(f.content == null || f.content.isEmpty() ? "（无文字）" : f.content);
            meta.setText("赞 " + f.like + " · 评论 " + f.comments + (f.images.isEmpty() ? "" : "   OK 看大图"));

            final String tg = "qav:" + f.uin;
            av.setTag(tg);
            av.setImageBitmap(null);
            ImgLoader.loadAvatar(QzoneActivity.this, f.uin, new ImgLoader.Cb() {
                @Override
                public void onBitmap(Bitmap b) {
                    if (tg.equals(av.getTag()) && b != null) av.setImageBitmap(b);
                }
            });
            if (f.images.isEmpty()) {
                img.setVisibility(View.GONE);
            } else {
                img.setVisibility(View.VISIBLE);
                String first = f.images.split(",")[0];
                final String t2 = "qimg:" + f.images;
                img.setTag(t2);
                img.setImageBitmap(null);
                ImgLoader.loadImage(QzoneActivity.this, first, 420, new ImgLoader.Cb() {
                    @Override
                    public void onBitmap(Bitmap b) {
                        if (t2.equals(img.getTag()) && b != null) img.setImageBitmap(b);
                    }
                });
            }
            return v;
        }
    }
}
