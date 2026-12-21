package com.zhuoshao.app;

import android.webkit.JavascriptInterface;

import org.json.JSONObject;

/**
 * 掌勺可选账号与云同步桥（window.ZhuoCloud）。
 * 所有方法都在 WebView 的 JS 桥线程里同步执行，直接返回 JSON 字符串（与服务器返回格式一致）。
 * 不登录时前端不会调用这里，App 依旧完全离线可用。
 */
public class CloudBridge {

    private static String err(String msg) {
        try {
            JSONObject j = new JSONObject();
            j.put("ok", false);
            j.put("error", msg);
            return j.toString();
        } catch (Exception e) {
            return "{\"ok\":false,\"error\":\"出错\"}";
        }
    }

    private static String authBody(String action, String... kv) throws Exception {
        JSONObject j = new JSONObject();
        j.put("action", action);
        for (int i = 0; i + 1 < kv.length; i += 2) j.put(kv[i], kv[i + 1]);
        return j.toString();
    }

    @JavascriptInterface
    public boolean available() {
        return true;
    }

    /** 探活：确认服务器在线 */
    @JavascriptInterface
    public String ping() {
        try {
            /* 2.4.2：改用 POST JSON probe，兼容只开放 POST 路由的服务器 */ OnlineApi.Resp r = OnlineApi.postJson("tts.php", null, "{\"action\":\"probe\",\"probe\":1}");
            return r.code == 200 ? r.text() : err("服务器暂时不可用（" + r.code + "）");
        } catch (Throwable e) {
            return err("连不上服务器，请检查网络后重试。");
        }
    }

    /** 2.4.0：发送邮箱验证码（purpose=register 注册 / reset 找回密码） */
    @JavascriptInterface
    public String sendCode(String email, String purpose) {
        try {
            String body = authBody("send_code", "email", email == null ? "" : email,
                    "purpose", purpose == null ? "" : purpose);
            OnlineApi.Resp r = OnlineApi.postJson("auth.php", null, body);
            String t = r.text();
            if (t.startsWith("{")) return t;
            return err("服务器返回异常（" + r.code + "）");
        } catch (Throwable e) {
            return err("连不上服务器，请检查网络后重试。");
        }
    }

    /** 2.4.0：注册（邮箱验证码 + 两次密码一致校验由服务端与前端共同把关） */
    @JavascriptInterface
    public String register(String username, String password, String password2, String email, String code) {
        try {
            String body = authBody("register", "username", username == null ? "" : username,
                    "password", password == null ? "" : password,
                    "password2", password2 == null ? "" : password2,
                    "email", email == null ? "" : email,
                    "code", code == null ? "" : code);
            OnlineApi.Resp r = OnlineApi.postJson("auth.php", null, body);
            String t = r.text();
            if (t.startsWith("{")) return t;
            return err("服务器返回异常（" + r.code + "）");
        } catch (Throwable e) {
            return err("连不上服务器，请检查网络后重试。");
        }
    }

    /** 2.4.0：邮箱验证码找回密码 */
    @JavascriptInterface
    public String resetPassword(String email, String code, String password, String password2) {
        try {
            String body = authBody("reset_password", "email", email == null ? "" : email,
                    "code", code == null ? "" : code,
                    "password", password == null ? "" : password,
                    "password2", password2 == null ? "" : password2);
            OnlineApi.Resp r = OnlineApi.postJson("auth.php", null, body);
            String t = r.text();
            if (t.startsWith("{")) return t;
            return err("服务器返回异常（" + r.code + "）");
        } catch (Throwable e) {
            return err("连不上服务器，请检查网络后重试。");
        }
    }

    @JavascriptInterface
    public String login(String account, String password) {
        try {
            String body = authBody("login", "account", account == null ? "" : account,
                    "password", password == null ? "" : password);
            OnlineApi.Resp r = OnlineApi.postJson("auth.php", null, body);
            String t = r.text();
            if (t.startsWith("{")) return t;
            return err("服务器返回异常（" + r.code + "）");
        } catch (Throwable e) {
            return err("连不上服务器，请检查网络后重试。");
        }
    }

    @JavascriptInterface
    public String logout(String token) {
        try {
            OnlineApi.Resp r = OnlineApi.postJson("auth.php", token, "{\"action\":\"logout\"}");
            String t = r.text();
            return t.startsWith("{") ? t : "{\"ok\":true}";
        } catch (Throwable e) {
            return "{\"ok\":true}";
        }
    }

    @JavascriptInterface
    public String me(String token) {
        try {
            OnlineApi.Resp r = OnlineApi.postJson("auth.php", token, "{\"action\":\"me\"}");
            String t = r.text();
            if (t.startsWith("{")) return t;
            return err("服务器返回异常（" + r.code + "）");
        } catch (Throwable e) {
            return err("连不上服务器，请检查网络后重试。");
        }
    }

    /** 2.1.1：注销账号并删除云端数据（Bearer + 密码二次校验） */
    @JavascriptInterface
    public String deleteAccount(String token, String password) {
        try {
            String body = authBody("delete", "password", password == null ? "" : password);
            OnlineApi.Resp r = OnlineApi.postJson("auth.php", token, body);
            String t = r.text();
            if (t.startsWith("{")) return t;
            return err("服务器返回异常（" + r.code + "）");
        } catch (Throwable e) {
            return err("连不上服务器，请检查网络后重试。");
        }
    }

    /** 拉取云端快照：{ok, rev, updated, data} */
    @JavascriptInterface
    public String pull(String token) {
        try {
            OnlineApi.Resp r = OnlineApi.request("GET", "sync.php", token, null);
            String t = r.text();
            if (t.startsWith("{")) return t;
            return err("服务器返回异常（" + r.code + "）");
        } catch (Throwable e) {
            return err("连不上服务器，请检查网络后重试。");
        }
    }

    /** 上传本机快照（dataJson 是各字段组成的 JSON 对象字符串） */
    @JavascriptInterface
    public String push(String token, String dataJson) {
        try {
            if (dataJson == null || !dataJson.startsWith("{")) return err("没有可上传的数据。");
            String body = "{\"data\":" + dataJson + "}";
            OnlineApi.Resp r = OnlineApi.postJson("sync.php", token, body);
            String t = r.text();
            if (t.startsWith("{")) return t;
            return err("服务器返回异常（" + r.code + "）");
        } catch (Throwable e) {
            return err("连不上服务器，请检查网络后重试。");
        }
    }
}