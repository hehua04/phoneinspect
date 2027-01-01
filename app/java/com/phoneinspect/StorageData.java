package com.phoneinspect;

import java.text.SimpleDateFormat;
import java.util.*;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

final class StorageData {
    static final int COOKIE = 0, LOCAL = 1, SESSION = 2;
    static final String[] NAMES = {"Cookie", "Local Storage", "Session Storage"};
    static final int MAX_VALUE = 512 * 1024;

    // Only numeric indices cross into the page. Neither a key nor a stored value becomes source code.
    static final String READ = "(function(kind,index){"
            + "try{var url=location.href,items=[],total=0;"
            + "if(!/^https?:/.test(url))return null;"
            + "if(kind===0){var c=document.cookie;if(c)c.split(';').forEach(function(pair){"
            + "var at=pair.indexOf('=');if(at<0)return;total++;"
            + "if(items.length<500)items.push([pair.slice(0,at).trim(),pair.slice(at+1)])});}"
            + "else{var s=kind===1?window.localStorage:window.sessionStorage;total=s.length;"
            + "if(index>=0){var k=s.key(index);if(k===null)return null;"
            + "var v=s.getItem(k);if(v===null)return null;"
            + "if(k.length>8192)return null;var n=524288;if(v.length>n&&(v.charCodeAt(n-1)&64512)===55296)n--;"
            + "return {url:url,key:k,length:v.length,value:v.slice(0,n)};}"
            + "var budget=131072;for(var i=0;i<total&&i<1000;i++){var key=s.key(i);"
            + "if(key===null||key.length>8192||key.length>budget)continue;"
            + "budget-=key.length;items.push([key,i]);}}"
            + "return {url:url,items:items,total:total};}catch(e){return null;}})";

    static final class Item {
        final String key, value, meta;
        final int index;
        Item(String key, String value, String meta, int index) {
            this.key = key;
            this.value = value;
            this.meta = meta;
            this.index = index;
        }
        boolean matches(String query) {
            return query.isEmpty() || key.toLowerCase(Locale.ROOT).contains(query)
                    || meta.toLowerCase(Locale.ROOT).contains(query);
        }
        String label() { return key.isEmpty() ? "（空键名）" : key; }
    }

    final List<Item> items = new ArrayList<>();
    int total;
    String source = "";

    static StorageData page(JSONObject response, int kind) throws JSONException {
        StorageData data = new StorageData();
        JSONArray rows = response.getJSONArray("items");
        data.total = response.getInt("total");
        data.source = kind == COOKIE ? "网页可见 · 不含 HttpOnly" : "当前主页面";
        for (int i = 0; i < Math.min(1000, rows.length()); i++) {
            JSONArray pair = rows.getJSONArray(i);
            String key = pair.getString(0);
            if (kind == COOKIE) {
                String value = pair.getString(1);
                data.items.add(new Item(key, value, "网页可见 · " + value.length() + " 字符", -1));
            } else data.items.add(new Item(key, null, "", pair.getInt(1)));
        }
        return data;
    }

    static String expires(boolean session, double seconds) {
        if (session) return "会话结束";
        if (seconds <= 0) return "未知";
        SimpleDateFormat fmt = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss 'UTC'", Locale.US);
        fmt.setTimeZone(TimeZone.getTimeZone("UTC"));
        return fmt.format(new Date((long) (seconds * 1000)));
    }

    static StorageData cookies(JSONArray rows) throws JSONException {
        StorageData data = new StorageData();
        data.source = "CDP · 当前网址适用";
        data.total = rows.length();
        for (int i = 0; i < Math.min(500, rows.length()); i++) {
            JSONObject c = rows.getJSONObject(i);
            String meta = c.optString("domain") + "  " + c.optString("path")
                    + (c.optBoolean("httpOnly") ? " · HttpOnly" : "")
                    + (c.optBoolean("secure") ? " · Secure" : "")
                    + "\nSameSite " + c.optString("sameSite", "未指定")
                    + " · 到期 " + expires(c.optBoolean("session"), c.optDouble("expires", -1));
            data.items.add(new Item(c.getString("name"), c.getString("value"), meta, -1));
        }
        return data;
    }
}
