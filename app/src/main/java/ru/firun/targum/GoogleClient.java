package ru.firun.targum;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

/** Minimal REST client for Cloud Translation Basic (v2) and Cloud Vision. */
final class GoogleClient {
    static final int MAX_ITEMS = 100;
    static final int MAX_CHARS = 4500;

    private final String translateUrl;
    private final String visionUrl;

    GoogleClient() {
        this("https://translation.googleapis.com", "https://vision.googleapis.com");
    }

    GoogleClient(String translateBase, String visionBase) {
        translateUrl = translateBase + "/language/translate/v2";
        visionUrl = visionBase + "/v1/images:annotate";
    }

    List<String> translate(String key, List<String> texts) throws IOException {
        try {
            JSONArray q = new JSONArray();
            for (String t : texts) q.put(t);
            JSONObject body = new JSONObject();
            body.put("q", q);
            body.put("source", "iw");
            body.put("target", "en");
            body.put("format", "text");
            JSONArray rows = post(translateUrl, key, body)
                    .getJSONObject("data").getJSONArray("translations");
            if (rows.length() != texts.size()) throw new IOException("Google returned an incomplete answer");
            List<String> out = new ArrayList<String>();
            for (int i = 0; i < rows.length(); i++) {
                out.add(rows.getJSONObject(i).getString("translatedText"));
            }
            return out;
        } catch (JSONException e) {
            throw new IOException("Unexpected answer from Google Translation");
        }
    }

    /** Returns the Hebrew paragraphs found in a base64 JPEG. */
    List<Block> readImage(String key, String base64Jpeg) throws IOException {
        try {
            JSONObject request = new JSONObject();
            request.put("image", new JSONObject().put("content", base64Jpeg));
            request.put("features", new JSONArray().put(new JSONObject().put("type", "TEXT_DETECTION")));
            request.put("imageContext", new JSONObject().put("languageHints", new JSONArray().put("iw")));
            JSONObject body = new JSONObject().put("requests", new JSONArray().put(request));
            JSONObject answer = post(visionUrl, key, body).getJSONArray("responses").getJSONObject(0);
            if (answer.has("error")) {
                throw new IOException(answer.getJSONObject("error").optString("message", "Vision error"));
            }
            return parseVision(answer);
        } catch (JSONException e) {
            throw new IOException("Unexpected answer from Google Vision");
        }
    }

    private static List<Block> parseVision(JSONObject answer) throws JSONException {
        List<Block> out = new ArrayList<Block>();
        JSONObject full = answer.optJSONObject("fullTextAnnotation");
        if (full == null) return out;
        JSONArray pages = full.getJSONArray("pages");
        for (int p = 0; p < pages.length(); p++) {
            JSONArray blocks = array(pages.getJSONObject(p), "blocks");
            for (int b = 0; b < blocks.length(); b++) {
                JSONArray paragraphs = array(blocks.getJSONObject(b), "paragraphs");
                for (int g = 0; g < paragraphs.length(); g++) {
                    JSONObject paragraph = paragraphs.getJSONObject(g);
                    String text = Hebrew.normalize(paragraphText(paragraph));
                    if (Hebrew.hasHebrew(text)) out.add(toBlock(text, paragraph));
                }
            }
        }
        return out;
    }

    private static String paragraphText(JSONObject paragraph) throws JSONException {
        StringBuilder text = new StringBuilder();
        JSONArray words = array(paragraph, "words");
        for (int w = 0; w < words.length(); w++) {
            JSONArray symbols = array(words.getJSONObject(w), "symbols");
            for (int s = 0; s < symbols.length(); s++) {
                JSONObject symbol = symbols.getJSONObject(s);
                text.append(symbol.optString("text"));
                JSONObject property = symbol.optJSONObject("property");
                JSONObject brk = property == null ? null : property.optJSONObject("detectedBreak");
                if (brk != null && !"HYPHEN".equals(brk.optString("type"))) text.append(' ');
            }
        }
        return text.toString();
    }

    private static Block toBlock(String text, JSONObject paragraph) throws JSONException {
        JSONArray v = paragraph.getJSONObject("boundingBox").getJSONArray("vertices");
        int left = Integer.MAX_VALUE, top = Integer.MAX_VALUE, right = 0, bottom = 0;
        for (int i = 0; i < v.length(); i++) {
            // Google leaves a coordinate out when it is zero.
            int x = v.getJSONObject(i).optInt("x", 0);
            int y = v.getJSONObject(i).optInt("y", 0);
            left = Math.min(left, x);
            top = Math.min(top, y);
            right = Math.max(right, x);
            bottom = Math.max(bottom, y);
        }
        return new Block(text, left, top, right, bottom);
    }

    private static JSONArray array(JSONObject o, String name) {
        JSONArray a = o.optJSONArray(name);
        return a == null ? new JSONArray() : a;
    }

    private static JSONObject post(String url, String key, JSONObject body)
            throws IOException, JSONException {
        HttpURLConnection c = (HttpURLConnection) new URL(url).openConnection();
        try {
            c.setConnectTimeout(8000);
            c.setReadTimeout(15000);
            c.setRequestMethod("POST");
            c.setDoOutput(true);
            c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
            // In a header, not the URL, so the key can't end up in a logged address.
            c.setRequestProperty("X-goog-api-key", key);
            OutputStream out = c.getOutputStream();
            out.write(body.toString().getBytes("UTF-8"));
            out.close();
            int code = c.getResponseCode();
            String answer = read(code < 400 ? c.getInputStream() : c.getErrorStream());
            if (code >= 400) throw new IOException(errorMessage(code, answer));
            return new JSONObject(answer);
        } finally {
            c.disconnect();
        }
    }

    private static String errorMessage(int code, String answer) {
        try {
            return "Google error " + code + ": "
                    + new JSONObject(answer).getJSONObject("error").getString("message");
        } catch (JSONException e) {
            return "Google error " + code;
        }
    }

    private static String read(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) > 0) out.write(buffer, 0, n);
        in.close();
        return out.toString("UTF-8");
    }
}
