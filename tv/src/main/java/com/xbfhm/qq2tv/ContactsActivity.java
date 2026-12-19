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

import java.util.ArrayList;
import java.util.List;

/** 联系人：群 + 好友，点进去就能开始聊天。 */
public class ContactsActivity extends Activity {

    private static class Item {
        String type, id, name, sub;
    }

    private final List<Item> items = new ArrayList<Item>();
    private ListView list;
    private TextView status;
    private BaseAdapter adapter;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private int selected = 0;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_contacts);
        list = (ListView) findViewById(R.id.ctList);
        status = (TextView) findViewById(R.id.ctStatus);
        adapter = new BaseAdapter() {
            @Override
            public int getCount() {
                return items.size();
            }

            @Override
            public Object getItem(int p) {
                return items.get(p);
            }

            @Override
            public long getItemId(int p) {
                return p;
            }

            @Override
            public View getView(int pos, View cv, ViewGroup parent) {
                View v = cv;
                if (v == null) v = LayoutInflater.from(ContactsActivity.this).inflate(R.layout.item_contact, parent, false);
                final Item it = items.get(pos);
                final ImageView av = (ImageView) v.findViewById(R.id.ctAvatar);
                TextView name = (TextView) v.findViewById(R.id.ctName);
                TextView sub = (TextView) v.findViewById(R.id.ctSub);
                name.setText(it.name);
                sub.setText(it.sub);
                av.setImageBitmap(null);
                final String tg = it.type + ":" + it.id;
                av.setTag(tg);
                if ("group".equals(it.type)) {
                    String u = Net.url(ContactsActivity.this, "/tv/avatar?gid=" + it.id);
                    ImgLoader.load(ContactsActivity.this, "gav:" + it.id, u, 100, new ImgLoader.Cb() {
                        @Override
                        public void onBitmap(Bitmap b) {
                            if (tg.equals(av.getTag()) && b != null) av.setImageBitmap(b);
                        }
                    });
                } else {
                    ImgLoader.loadAvatar(ContactsActivity.this, it.id, new ImgLoader.Cb() {
                        @Override
                        public void onBitmap(Bitmap b) {
                            if (tg.equals(av.getTag()) && b != null) av.setImageBitmap(b);
                        }
                    });
                }
                v.setBackgroundColor(pos == selected ? 0xFF17202E : 0x00000000);
                return v;
            }
        };
        list.setAdapter(adapter);
        list.setItemsCanFocus(false);
        load();
    }

    private void load() {
        status.setText("加载联系人…");
        new Thread(new Runnable() {
            @Override
            public void run() {
                try {
                    String resp = Net.get(ContactsActivity.this, "/tv/contacts");
                    JSONObject o = new JSONObject(resp);
                    final List<Item> out = new ArrayList<Item>();
                    JSONArray gs = o.optJSONArray("groups");
                    if (gs != null) {
                        for (int i = 0; i < gs.length(); i++) {
                            JSONObject g = gs.optJSONObject(i);
                            if (g == null) continue;
                            Item it = new Item();
                            it.type = "group";
                            it.id = g.optString("gid", "");
                            it.name = g.optString("name", it.id);
                            it.sub = "群聊 · " + g.optInt("count", 0) + " 人";
                            out.add(it);
                        }
                    }
                    JSONArray fs = o.optJSONArray("friends");
                    if (fs != null) {
                        for (int i = 0; i < fs.length(); i++) {
                            JSONObject f = fs.optJSONObject(i);
                            if (f == null) continue;
                            Item it = new Item();
                            it.type = "private";
                            it.id = f.optString("uin", "");
                            it.name = f.optString("name", it.id);
                            it.sub = "好友";
                            out.add(it);
                        }
                    }
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            items.clear();
                            items.addAll(out);
                            adapter.notifyDataSetChanged();
                            status.setText("共 " + items.size() + " 个联系人 · 上下选择 · OK 进入聊天");
                        }
                    });
                } catch (Throwable t) {
                    final String err = t.toString();
                    ui.post(new Runnable() {
                        @Override
                        public void run() {
                            status.setText("加载失败：" + err);
                        }
                    });
                }
            }
        }, "qq2tv-contacts").start();
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_BACK) {
            finish();
            return true;
        }
        if (items.isEmpty()) return true;
        if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
            selected = Math.min(items.size() - 1, selected + 1);
            refresh();
        } else if (k == KeyEvent.KEYCODE_DPAD_UP) {
            selected = Math.max(0, selected - 1);
            refresh();
        } else if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) {
            Item it = items.get(selected);
            Intent i = new Intent(this, ChatActivity.class);
            i.putExtra("type", it.type);
            i.putExtra("peer", it.id);
            i.putExtra("name", it.name);
            startActivity(i);
        }
        return true;
    }

    private void refresh() {
        adapter.notifyDataSetChanged();
        list.setSelection(selected);
    }
}
