package com.xbfhm.qq2tv;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.BaseAdapter;
import android.widget.ListView;
import android.widget.TextView;

/** 更多功能：联系人 / 好友动态 / 设置。 */
public class HubActivity extends Activity {

    private final String[] items = new String[]{
            "我的 QQ（登录 / 资料）",
            "联系人（好友 & 群）",
            "好友动态（QQ 空间）",
            "检查更新（当前 " + Updater.currentVersion(this) + "）",
            "服务器设置"
    };
    private int selected = 0;
    private ListView list;

    @Override
    protected void onCreate(Bundle b) {
        super.onCreate(b);
        setContentView(R.layout.activity_hub);
        list = (ListView) findViewById(R.id.hubList);
        list.setAdapter(new BaseAdapter() {
            @Override
            public int getCount() {
                return items.length;
            }

            @Override
            public Object getItem(int p) {
                return items[p];
            }

            @Override
            public long getItemId(int p) {
                return p;
            }

            @Override
            public View getView(int pos, View cv, ViewGroup parent) {
                View v = cv;
                if (v == null) v = LayoutInflater.from(HubActivity.this).inflate(R.layout.item_hub, parent, false);
                TextView t = (TextView) v.findViewById(R.id.hubText);
                t.setText(items[pos]);
                v.setBackgroundColor(pos == selected ? 0xFF17202E : 0x00000000);
                return v;
            }
        });
        list.setItemsCanFocus(false);
        list.setSelection(0);
    }

    @Override
    public boolean dispatchKeyEvent(KeyEvent e) {
        if (e.getAction() != KeyEvent.ACTION_DOWN) return true;
        int k = e.getKeyCode();
        if (k == KeyEvent.KEYCODE_BACK) {
            finish();
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_DOWN) {
            selected = Math.min(items.length - 1, selected + 1);
            refresh();
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_UP) {
            selected = Math.max(0, selected - 1);
            refresh();
            return true;
        }
        if (k == KeyEvent.KEYCODE_DPAD_CENTER || k == KeyEvent.KEYCODE_ENTER) {
            if (selected == 0) startActivity(new Intent(this, AccountActivity.class));
            else if (selected == 1) startActivity(new Intent(this, ContactsActivity.class));
            else if (selected == 2) startActivity(new Intent(this, QzoneActivity.class));
            else if (selected == 3) Updater.checkAndPrompt(this, true);
            else startActivity(new Intent(this, SettingsActivity.class));
            return true;
        }
        return true;
    }

    private void refresh() {
        ((BaseAdapter) list.getAdapter()).notifyDataSetChanged();
        list.setSelection(selected);
    }
}
