package net.gingerbread.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Base64;
import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.net.ssl.SSLSocket;
import javax.net.ssl.SSLSocketFactory;
import org.json.JSONArray;
import org.json.JSONObject;

/* loaded from: classes2.dex */
class GBMail {
    static final int COUNT = 30;
    final InputStream in;
    final OutputStream out;
    final SSLSocket socket;
    int tag = 1;

    static SharedPreferences prefs(Context context) {
        return context.getSharedPreferences("gbmail", 0);
    }

    static String host(String str, String str2) {
        if ("gmail".equals(str)) {
            return "imap.gmail.com";
        }
        String lowerCase = str2.contains("@") ? str2.substring(str2.indexOf(64) + 1).toLowerCase(Locale.ROOT) : "";
        return (lowerCase.equals("gmail.com") || lowerCase.equals("googlemail.com")) ? "imap.gmail.com" : (lowerCase.equals("outlook.com") || lowerCase.equals("hotmail.com") || lowerCase.equals("live.com") || lowerCase.equals("msn.com")) ? "outlook.office365.com" : lowerCase.startsWith("yahoo.") ? "imap.mail.yahoo.com" : (lowerCase.equals("icloud.com") || lowerCase.equals("me.com") || lowerCase.equals("mac.com")) ? "imap.mail.me.com" : lowerCase.startsWith("yandex.") ? "imap.yandex.com" : lowerCase.equals("aol.com") ? "imap.aol.com" : (lowerCase.equals("gmx.com") || lowerCase.equals("gmx.net")) ? "imap.gmx.com" : lowerCase.equals("mail.ru") ? "imap.mail.ru" : "imap." + lowerCase;
    }

    GBMail(String str) throws Exception {
        this.socket = (SSLSocket) SSLSocketFactory.getDefault().createSocket(str, 993);
        this.socket.setSoTimeout(20000);
        this.socket.startHandshake();
        this.in = new BufferedInputStream(this.socket.getInputStream());
        this.out = this.socket.getOutputStream();
        readLine();
    }

    void close() {
        try {
            this.socket.close();
        } catch (Exception e) {
        }
    }

    String readLine() throws Exception {
        int read;
        ByteArrayOutputStream byteArrayOutputStream = new ByteArrayOutputStream();
        while (true) {
            read = this.in.read();
            if (read == -1 || read == 10) {
                break;
            }
            if (read != 13) {
                byteArrayOutputStream.write(read);
            }
        }
        if (read == -1 && byteArrayOutputStream.size() == 0) {
            throw new Exception("closed");
        }
        return new String(byteArrayOutputStream.toByteArray(), "ISO-8859-1");
    }

    byte[] readBytes(int i) throws Exception {
        byte[] bArr = new byte[i];
        int i2 = 0;
        while (i2 < i) {
            int read = this.in.read(bArr, i2, i - i2);
            if (read < 0) {
                throw new Exception("closed");
            }
            i2 += read;
        }
        return bArr;
    }

    List<String> command(String str) throws Exception {
        String readLine;
        StringBuilder append = new StringBuilder().append("a");
        int i = this.tag;
        this.tag = i + 1;
        String sb = append.append(i).toString();
        this.out.write((sb + " " + str + "\r\n").getBytes("UTF-8"));
        this.out.flush();
        ArrayList arrayList = new ArrayList();
        StringBuilder sb2 = null;
        while (true) {
            readLine = readLine();
            if (sb2 == null) {
                if (readLine.startsWith(sb + " ")) {
                    break;
                }
                sb2 = new StringBuilder();
            }
            Matcher matcher = Pattern.compile("\\{(\\d+)\\}$").matcher(readLine);
            if (matcher.find()) {
                sb2.append((CharSequence) readLine, 0, matcher.start()).append((char) 1);
                sb2.append(new String(readBytes(Integer.parseInt(matcher.group(1))), "ISO-8859-1")).append((char) 1);
            } else {
                sb2.append(readLine);
                arrayList.add(sb2.toString());
                sb2 = null;
            }
        }
        if (readLine.startsWith(sb + " OK")) {
            return arrayList;
        }
        throw new Exception(readLine.substring(sb.length() + 1));
    }

    static String q(String str) {
        return "\"" + str.replace("\\", "\\\\").replace("\"", "\\\"") + "\"";
    }

    void login(String str, String str2) throws Exception {
        command("LOGIN " + q(str) + " " + q(str2));
    }

    JSONArray inbox() throws Exception {
        int i;
        int i2 = 0;
        Iterator<String> it = command("EXAMINE INBOX").iterator();
        while (true) {
            i = i2;
            if (!it.hasNext()) {
                break;
            }
            Matcher matcher = Pattern.compile("^\\* (\\d+) EXISTS").matcher(it.next());
            i2 = matcher.find() ? Integer.parseInt(matcher.group(1)) : i;
        }
        JSONArray jSONArray = new JSONArray();
        if (i == 0) {
            return jSONArray;
        }
        for (String str : command("FETCH " + Math.max(1, (i - 30) + 1) + ":" + i + " (UID FLAGS INTERNALDATE BODY.PEEK[HEADER.FIELDS (FROM SUBJECT DATE CONTENT-TYPE CONTENT-TRANSFER-ENCODING)] BODY.PEEK[1]<0.4000>)")) {
            if (str.startsWith("* ") && str.contains("FETCH")) {
                try {
                    jSONArray.put(parse(str));
                } catch (Exception e) {
                }
            }
        }
        JSONArray jSONArray2 = new JSONArray();
        for (int length = jSONArray.length() - 1; length >= 0; length--) {
            jSONArray2.put(jSONArray.get(length));
        }
        return jSONArray2;
    }

    static JSONObject parse(String str) throws Exception {
        String str2;
        String str3;
        int i = 0;
        JSONObject jSONObject = new JSONObject();
        Matcher matcher = Pattern.compile("UID (\\d+)").matcher(str);
        if (matcher.find()) {
            jSONObject.put("uid", matcher.group(1));
        }
        Matcher matcher2 = Pattern.compile("FLAGS \\(([^)]*)\\)").matcher(str);
        jSONObject.put("seen", matcher2.find() && matcher2.group(1).contains("\\Seen"));
        String[] split = str.split("\u0001");
        String str4 = "";
        String str5 = "";
        while (true) {
            int i2 = i;
            if (i2 + 1 >= split.length) {
                break;
            }
            String str6 = split[i2];
            String str7 = split[i2 + 1];
            if (str6.contains("HEADER.FIELDS")) {
                str4 = str7;
            } else if (str6.contains("BODY[1]")) {
                str5 = str7;
            }
            i = i2 + 2;
        }
        String replaceAll = str4.replaceAll("\r?\n[ \t]+", " ");
        String field = field(replaceAll, "From");
        String field2 = field(replaceAll, "Subject");
        String field3 = field(replaceAll, "Date");
        String lowerCase = field(replaceAll, "Content-Type").toLowerCase(Locale.ROOT);
        String lowerCase2 = field(replaceAll, "Content-Transfer-Encoding").toLowerCase(Locale.ROOT);
        String words = words(field);
        String words2 = words(field2);
        Matcher matcher3 = Pattern.compile("^\\s*\"?([^\"<]*)\"?\\s*<([^>]+)>").matcher(words);
        if (matcher3.find()) {
            str3 = matcher3.group(1).trim();
            String trim = matcher3.group(2).trim();
            if (str3.isEmpty()) {
                str2 = trim;
                str3 = trim;
            } else {
                str2 = trim;
            }
        } else {
            str2 = words;
            str3 = words;
        }
        jSONObject.put("from", str3);
        jSONObject.put("address", str2);
        jSONObject.put("subject", words2);
        jSONObject.put("date", field3);
        Matcher matcher4 = Pattern.compile("INTERNALDATE \"([^\"]+)\"").matcher(str);
        if (matcher4.find()) {
            try {
                jSONObject.put("when", new SimpleDateFormat("dd-MMM-yyyy HH:mm:ss Z", Locale.US).parse(matcher4.group(1)).getTime());
            } catch (Exception e) {
            }
        }
        jSONObject.put("body", text(str5, lowerCase, lowerCase2));
        return jSONObject;
    }

    static String field(String str, String str2) {
        Matcher matcher = Pattern.compile("(?im)^" + str2 + ":\\s*(.*)$").matcher(str);
        return matcher.find() ? matcher.group(1).trim() : "";
    }

    static Charset cs(String str) {
        try {
            return Charset.forName(str);
        } catch (Exception e) {
            return Charset.forName("UTF-8");
        }
    }

    static String words(String str) {
        String group;
        try {
            str = new String(str.getBytes("ISO-8859-1"), "UTF-8");
        } catch (Exception e) {
        }
        Matcher matcher = Pattern.compile("=\\?([^?]+)\\?([bBqQ])\\?([^?]*)\\?=\\s*").matcher(str);
        StringBuffer stringBuffer = new StringBuffer();
        while (matcher.find()) {
            try {
                group = new String(matcher.group(2).equalsIgnoreCase("B") ? Base64.decode(matcher.group(3), 0) : qp(matcher.group(3).replace('_', ' ')), cs(matcher.group(1)));
            } catch (Exception e2) {
                group = matcher.group(3);
            }
            matcher.appendReplacement(stringBuffer, Matcher.quoteReplacement(group));
        }
        matcher.appendTail(stringBuffer);
        return stringBuffer.toString().trim();
    }

    /** Quoted-printable: =XX bytes, "=" at a line end joins the lines. */
    static byte[] qp(String s) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        int i = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (c == '=') {
                if (i + 1 < n && s.charAt(i + 1) == '\n') { i += 2; continue; }
                if (i + 2 < n && s.charAt(i + 1) == '\r' && s.charAt(i + 2) == '\n') { i += 3; continue; }
                if (i + 2 < n) {
                    try { out.write(Integer.parseInt(s.substring(i + 1, i + 3), 16)); i += 3; continue; } catch (Exception ignored) { }
                }
            }
            out.write(c & 255);
            i++;
        }
        return out.toByteArray();
    }

    /* JADX WARN: Can't wrap try/catch for region: R(14:0|1|(1:3)|4|(4:33|(7:35|(1:37)|38|(1:40)|41|(1:43)|(1:45))|46|(8:48|11|12|(1:14)(2:27|(1:29)(1:30))|15|(1:26)(1:19)|20|(2:22|23)(1:25)))|10|11|12|(0)(0)|15|(1:17)|26|20|(0)(0)) */
    /* JADX WARN: Code restructure failed: missing block: B:32:0x0155, code lost:
    
        r0 = r8.getBytes();
    /** A message body as plain text: the first part of a multipart message, decoded (base64 / quoted-printable), HTML
        turned into text, at most 3000 characters. */
    static String text(String body, String type, String encoding) {
        try {
            Pattern charsetRe = Pattern.compile("charset=\"?([^\";\\s]+)");
            Matcher m = charsetRe.matcher(type);
            String charset = m.find() ? m.group(1) : "UTF-8";
            String lower = body.toLowerCase(Locale.ROOT);
            if (type.startsWith("multipart/") || body.startsWith("--") || lower.startsWith("content-type")) {
                int at = lower.indexOf("content-type:");
                if (at >= 0) {
                    type = lower.substring(at, Math.min(lower.length(), at + 300));
                    Matcher c = charsetRe.matcher(type);
                    if (c.find()) charset = c.group(1);
                    Matcher e = Pattern.compile("content-transfer-encoding:\\s*([\\w-]+)").matcher(lower.substring(at));
                    if (e.find()) encoding = e.group(1);
                    int start = body.indexOf("\r\n\r\n", at);
                    if (start < 0) start = body.indexOf("\n\n", at);
                    if (start >= 0) body = body.substring(start).trim();
                }
                int end = body.indexOf("\n--");
                if (end > 0) body = body.substring(0, end);
            }
            byte[] bytes;
            if (encoding.contains("base64")) bytes = Base64.decode(body.replaceAll("[^A-Za-z0-9+/=]", ""), Base64.DEFAULT);
            else if (encoding.contains("quoted")) bytes = qp(body);
            else bytes = body.getBytes("ISO-8859-1");
            String s = new String(bytes, cs(charset));
            if (type.contains("html") || s.trim().startsWith("<")) {
                s = s.replaceAll("(?is)<(style|script|head)[^>]*>.*?</\\1>", " ")
                        .replaceAll("(?i)<br\\s*/?>|</p>|</div>|</tr>", "\n")
                        .replaceAll("<[^>]+>", " ")
                        .replace("&nbsp;", " ").replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">")
                        .replace("&quot;", "\"").replace("&#39;", "'");
            }
            s = s.replaceAll("[ \\t\\u00a0]+", " ").replaceAll("\\s*\n\\s*(\n\\s*)+", "\n\n").trim();
            return s.length() > 3000 ? s.substring(0, 3000) : s;
        } catch (Exception e) {
            return "";
        }
    }

    /** Signs in to the account's IMAP server, keeps the sign-in, and returns the newest messages. */
    static String signIn(Context context, String kind, String user, String pass) {
        JSONObject o = new JSONObject();
        String host = host(kind, user);
        GBMail mail = null;
        try {
            mail = new GBMail(host);
            mail.login(user, pass);
            JSONArray inbox = mail.inbox();
            prefs(context).edit().putString(kind + "_user", user).putString(kind + "_pass", pass).putString(kind + "_host", host).apply();
            o.put("ok", true);
            o.put("user", user);
            o.put("messages", inbox);
        } catch (Exception e) {
            try { o.put("ok", false); o.put("error", String.valueOf(e.getMessage())); o.put("host", host); } catch (Exception ignored) { }
        } finally {
            if (mail != null) mail.close();
        }
        return o.toString();
    }

    /** The newest messages of a signed-in account. */
    static String fetch(Context context, String kind) {
        JSONObject o = new JSONObject();
        SharedPreferences p = prefs(context);
        String user = p.getString(kind + "_user", ""), pass = p.getString(kind + "_pass", ""), host = p.getString(kind + "_host", "");
        GBMail mail = null;
        try {
            if (user.isEmpty()) throw new Exception("no account");
            mail = new GBMail(host);
            mail.login(user, pass);
            o.put("ok", true);
            o.put("user", user);
            o.put("messages", mail.inbox());
        } catch (Exception e) {
            try { o.put("ok", false); o.put("error", String.valueOf(e.getMessage())); } catch (Exception ignored) { }
        } finally {
            if (mail != null) mail.close();
        }
        return o.toString();
    }
}
