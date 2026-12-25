package ru.firun.targum;

import static org.junit.Assert.*;

import org.json.JSONArray;
import org.json.JSONObject;
import org.junit.Test;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class LogicTest {
    @Test public void detectsHebrew() {
        assertTrue(Hebrew.hasHebrew("Total: סה״כ 12"));
        assertFalse(Hebrew.hasHebrew("Привет, hello 123"));
        assertFalse(Hebrew.hasHebrew(null));
        assertFalse(Hebrew.hasHebrew(""));
    }

    @Test public void normalizes() {
        assertEquals("שלום עולם", Hebrew.normalize("\u200F  שלום \n\u00A0 עולם \u202C"));
        assertEquals(Hebrew.MAX_SEGMENT, Hebrew.normalize(new String(new char[9000]).replace('\0', 'א')).length());
    }

    @Test public void batchesWithinLimits() {
        List<List<String>> b = Hebrew.batches(Arrays.asList("aaaa", "bbbb", "cc", "d", "eeeeeeeeeeee"), 2, 8);
        assertEquals(Arrays.asList(Arrays.asList("aaaa", "bbbb"), Arrays.asList("cc", "d"),
                Arrays.asList("eeeeeeeeeeee")), b);
        assertTrue(Hebrew.batches(Collections.<String>emptyList(), 2, 8).isEmpty());
    }

    @Test public void reusesTranslationsWhenOnlyNumbersChange() {
        NumberTemplate t = NumberTemplate.from("נותרו 12 דקות ו 30 שניות", "30 seconds and 12 minutes left");
        String next = "נותרו 11 דקות ו 5 שניות";
        assertEquals(t.source, NumberTemplate.mask(next));
        assertEquals("5 seconds and 11 minutes left", NumberTemplate.fill(t.target, next));
    }

    @Test public void refusesUnsafeTemplates() {
        assertNull(NumberTemplate.from("שלום", "hello"));
        assertNull(NumberTemplate.from("בשעה 12:12", "at 12:12"));
        assertNull(NumberTemplate.from("יש 2 ילדים", "two children"));
        assertNull(NumberTemplate.from("1,000 שקל", "1000 shekels"));
    }

    private static GoogleClient client(TestServer s) { return new GoogleClient(s.url(), s.url()); }

    @Test public void translatesInOrder() throws Exception {
        TestServer s = new TestServer(200, new TestServer.Reply() {
            @Override public String to(TestServer.Request r, String body) throws Exception {
                assertEquals("/language/translate/v2", r.path);
                assertEquals("KEY", r.header("X-goog-api-key"));
                JSONObject o = new JSONObject(body);
                assertEquals("iw", o.getString("source"));
                assertEquals("en", o.getString("target"));
                assertEquals("text", o.getString("format"));
                JSONArray rows = new JSONArray();
                for (int i = 0; i < o.getJSONArray("q").length(); i++) {
                    rows.put(new JSONObject().put("translatedText", "EN:" + o.getJSONArray("q").getString(i)));
                }
                return new JSONObject().put("data", new JSONObject().put("translations", rows)).toString();
            }
        });
        try {
            assertEquals(Arrays.asList("EN:שלום", "EN:תודה"),
                    client(s).translate("KEY", Arrays.asList("שלום", "תודה")));
        } finally { s.stop(); }
    }

    @Test public void surfacesGoogleErrors() throws Exception {
        TestServer s = new TestServer(403, new TestServer.Reply() {
            @Override public String to(TestServer.Request r, String body) {
                return "{\"error\":{\"code\":403,\"message\":\"API not enabled\"}}";
            }
        });
        try {
            client(s).translate("KEY", Arrays.asList("שלום"));
            fail();
        } catch (IOException e) {
            assertEquals("Google error 403: API not enabled", e.getMessage());
        } finally { s.stop(); }
    }

    @Test public void readsVisionParagraphs() throws Exception {
        TestServer s = new TestServer(200, new TestServer.Reply() {
            @Override public String to(TestServer.Request r, String body) throws Exception {
                assertEquals("/v1/images:annotate", r.path);
                JSONObject q = new JSONObject(body).getJSONArray("requests").getJSONObject(0);
                assertEquals("iw", q.getJSONObject("imageContext").getJSONArray("languageHints").getString(0));
                String brk = "\"property\":{\"detectedBreak\":{\"type\":\"SPACE\"}}";
                return "{\"responses\":[{\"fullTextAnnotation\":{\"pages\":[{\"blocks\":[{\"paragraphs\":["
                        + "{\"boundingBox\":{\"vertices\":[{\"y\":10},{\"x\":90,\"y\":10},{\"x\":90,\"y\":40},{\"y\":40}]},"
                        + "\"words\":[{\"symbols\":[{\"text\":\"ש\"},{\"text\":\"ם\"," + brk + "}]},{\"symbols\":[{\"text\":\"א\"}]}]},"
                        + "{\"boundingBox\":{\"vertices\":[{\"x\":1,\"y\":1}]},\"words\":[{\"symbols\":[{\"text\":\"A\"}]}]}"
                        + "]}]}]}}]}";
            }
        });
        try {
            assertEquals(Collections.singletonList(new Block("שם א", 0, 10, 90, 40)),
                    client(s).readImage("KEY", "abc"));
        } finally { s.stop(); }
        TestServer empty = new TestServer(200, new TestServer.Reply() {
            @Override public String to(TestServer.Request r, String body) { return "{\"responses\":[{}]}"; }
        });
        try {
            assertTrue(client(empty).readImage("KEY", "abc").isEmpty());
        } finally { empty.stop(); }
    }
}
