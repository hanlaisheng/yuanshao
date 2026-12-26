package com.zhuoshao.app;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.crypto.Cipher;
import javax.crypto.spec.IvParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/**
 * 源勺在线服务的最小 HTTP 客户端。
 * 站点（hls.gt.tc）前面有一层 JS 校验：首次访问会返回一段带 a/b/c 三个十六进制串的 HTML，
 * 浏览器里由 slowAES 解密出 __test cookie。App 里用 Java 的 AES/CBC/NoPadding 做同一件事，
 * 拿到 cookie 后重试即可。只在用户选择「在线语音 / 账号同步 / 检查更新」时才会联网。
 */
public class OnlineApi {

    /** 2.1.1：地址统一在 AppConfig.API_BASE，这里保留常量名兼容旧调用点 */
    public static final String BASE = AppConfig.API_BASE;
    private static final String UA =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/158.0.0.0 Safari/537.36";
    private static volatile String cookie = "";
    private static final Object LOCK = new Object();
    private static final Pattern CH = Pattern.compile(
            "a=toNumbers\\(\"([0-9a-fA-F]+)\"\\),b=toNumbers\\(\"([0-9a-fA-F]+)\"\\),c=toNumbers\\(\"([0-9a-fA-F]+)\"\\)");

    public static class Resp {
        public int code;
        public String contentType = "";
        public byte[] body = new byte[0];

        public String text() {
            try {
                return new String(body, "UTF-8");
            } catch (Exception e) {
                return "";
            }
        }
    }

    private static Resp once(String method, String path, String token, String jsonBody) throws IOException {
        HttpURLConnection c = null;
        try {
            URL u = new URL(BASE + path);
            c = (HttpURLConnection) u.openConnection();
            c.setInstanceFollowRedirects(true);
            c.setConnectTimeout(9000);
            c.setReadTimeout(25000);
            c.setRequestMethod(method);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Accept", "*/*");
            c.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9");
            if (cookie.length() > 0) c.setRequestProperty("Cookie", cookie);
            if (token != null && token.length() > 0) c.setRequestProperty("Authorization", "Bearer " + token);
            if (jsonBody != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                byte[] b = jsonBody.getBytes("UTF-8");
                c.setFixedLengthStreamingMode(b.length);
                OutputStream os = c.getOutputStream();
                os.write(b);
                os.flush();
                os.close();
            }
            int code = c.getResponseCode();
            InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
            Resp r = new Resp();
            r.code = code;
            r.contentType = c.getContentType() == null ? "" : c.getContentType();
            if (is != null) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
                is.close();
                r.body = bo.toByteArray();
            }
            return r;
        } finally {
            if (c != null) {
                try {
                    c.disconnect();
                } catch (Exception ignored) {
                }
            }
        }
    }

    /** 2.7.0：二进制上传（打卡照片 / 短视频）；与 once 保持同一套站点校验 Cookie 逻辑 */
    private static Resp onceRaw(String method, String path, String token, String contentType, byte[] body) throws IOException {
        HttpURLConnection c = null;
        try {
            URL u = new URL(BASE + path);
            c = (HttpURLConnection) u.openConnection();
            c.setInstanceFollowRedirects(true);
            c.setConnectTimeout(9000);
            c.setReadTimeout(60000);
            c.setRequestMethod(method);
            c.setRequestProperty("User-Agent", UA);
            c.setRequestProperty("Accept", "application/json,*/*");
            c.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9");
            if (cookie.length() > 0) c.setRequestProperty("Cookie", cookie);
            if (token != null && token.length() > 0) c.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                c.setDoOutput(true);
                c.setRequestProperty("Content-Type", contentType == null ? "application/octet-stream" : contentType);
                c.setFixedLengthStreamingMode(body.length);
                OutputStream os = c.getOutputStream();
                os.write(body);
                os.flush();
                os.close();
            }
            int code = c.getResponseCode();
            InputStream is = code >= 400 ? c.getErrorStream() : c.getInputStream();
            Resp r = new Resp();
            r.code = code;
            r.contentType = c.getContentType() == null ? "" : c.getContentType();
            if (is != null) {
                ByteArrayOutputStream bo = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                int n;
                while ((n = is.read(buf)) > 0) bo.write(buf, 0, n);
                is.close();
                r.body = bo.toByteArray();
            }
            return r;
        } finally {
            if (c != null) {
                try {
                    c.disconnect();
                } catch (Exception ignored) {
                }
            }
        }
    }

    private static boolean isChallenge(Resp r) {
        if (r == null || r.body == null || r.body.length < 20 || r.body.length > 8192) return false;
        String t = r.text();
        return t.indexOf("slowAES.decrypt") >= 0 && t.indexOf("toNumbers") >= 0;
    }

    /** slowAES.decrypt(c, 2, a, b) 等价于 AES-128-CBC 无填充解密，返回值即 cookie 的十六进制串 */
    private static String solveCookie(String html) {
        try {
            Matcher m = CH.matcher(html);
            if (!m.find()) return null;
            byte[] a = hexToBytes(m.group(1));
            byte[] b = hexToBytes(m.group(2));
            byte[] c = hexToBytes(m.group(3));
            Cipher ci = Cipher.getInstance("AES/CBC/NoPadding");
            ci.init(Cipher.DECRYPT_MODE, new SecretKeySpec(a, "AES"), new IvParameterSpec(b));
            byte[] p = ci.doFinal(c);
            StringBuilder sb = new StringBuilder();
            for (byte x : p) sb.append(String.format("%02x", x & 0xff));
            return "__test=" + sb.toString();
        } catch (Throwable e) {
            return null;
        }
    }

    private static byte[] hexToBytes(String s) {
        int n = s.length() / 2;
        byte[] out = new byte[n];
        for (int i = 0; i < n; i++) out[i] = (byte) Integer.parseInt(s.substring(i * 2, i * 2 + 2), 16);
        return out;
    }

    /** 统一入口：自动处理站点校验并重试一次 */
    public static Resp request(String method, String path, String token, String jsonBody) throws IOException {
        synchronized (LOCK) {
            Resp r = once(method, path, token, jsonBody);
            if (isChallenge(r)) {
                String ck = solveCookie(r.text());
                if (ck != null) {
                    cookie = ck;
                    r = once(method, path, token, jsonBody);
                }
            }
            return r;
        }
    }

    public static Resp getJson(String path) throws IOException {
        return request("GET", path, null, null);
    }

    public static Resp postJson(String path, String token, String jsonBody) throws IOException {
        return request("POST", path, token, jsonBody);
    }

    private static String jsonError(Resp r, String fallback) {
        String msg = fallback;
        try {
            String t = r == null ? "" : r.text();
            if (t.startsWith("{")) {
                org.json.JSONObject j = new org.json.JSONObject(t);
                if (j.has("error")) msg = j.optString("error", msg);
            }
        } catch (Exception ignored) {
        }
        return msg;
    }

    /** 2.7.0：上传打卡媒体到 media.php（服务器单文件上限 30MB；失败时由调用方按静默失败处理） */
    public static Resp uploadMedia(String id, String kind, String token, String contentType, byte[] body) throws IOException {
        String q = "?id=" + URLEncoder.encode(id == null ? "" : id, "UTF-8")
                + "&kind=" + URLEncoder.encode(kind == null ? "photo" : kind, "UTF-8");
        synchronized (LOCK) {
            Resp r = onceRaw("POST", "media.php" + q, token, contentType, body);
            if (isChallenge(r)) {
                String ck = solveCookie(r.text());
                if (ck != null) {
                    cookie = ck;
                    r = onceRaw("POST", "media.php" + q, token, contentType, body);
                }
            }
            return r;
        }
    }

    /** 2.7.0：删除云端打卡媒体（删除单条记录 / 清空记录时调用） */
    public static void deleteMedia(String token, String id) {
        if (token == null || token.length() == 0 || id == null || id.length() == 0) return;
        try {
            org.json.JSONObject req = new org.json.JSONObject();
            req.put("action", "delete");
            req.put("id", id);
            postJson("media.php", token, req.toString());
        } catch (Throwable ignored) {
        }
    }

    /**
     * 2.4.2：探测服务器已安装的语音模型目录（POST JSON probe，避免依赖 GET 路由）。
     * 返回服务器原始 JSON 字符串；HTTP/网络错误抛 IOException。
     */
    public static String probeTts() throws IOException {
        Resp r = postJson("tts.php", null, "{\"action\":\"probe\",\"probe\":1}");
        String ct = r.contentType == null ? "" : r.contentType.toLowerCase();
        if (r.code != 200 || ct.indexOf("json") < 0) {
            throw new IOException(jsonError(r, "服务器语音目录不可用（HTTP " + r.code + "）"));
        }
        return r.text();
    }

    /**
     * 2.4.2：按服务器上已安装的模型+音色取在线语音（POST JSON，返回 mp3 或 wav 字节）。
     * model / voice 必须来自 probe 目录；不再硬编码 xiaoxiao。
     */
    public static byte[] getTts(String text, String lang, String model, String voice, int pitch) throws IOException {
        org.json.JSONObject req = new org.json.JSONObject();
        try {
            req.put("text", text == null ? "" : text);
            req.put("lang", lang == null ? "zh-CN" : lang);
            req.put("model", model == null ? "" : model);
            req.put("voice", voice == null ? "" : voice);
            req.put("pitch", pitch);
        } catch (Exception e) {
            throw new IOException("构造语音请求失败");
        }
        Resp r = postJson("tts.php", null, req.toString());
        String ct = r.contentType == null ? "" : r.contentType.toLowerCase();
        if (r.code != 200 || ct.indexOf("audio") < 0) {
            throw new IOException(jsonError(r, "在线语音暂时不可用（HTTP " + r.code + "）"));
        }
        if (r.body.length < 400) throw new IOException("在线语音数据为空");
        return r.body;
    }
}