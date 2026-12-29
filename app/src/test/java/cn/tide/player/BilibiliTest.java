package cn.tide.player;

import java.io.IOException;
import java.util.Map;
import java.util.TreeMap;
import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import static org.junit.Assert.*;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class BilibiliTest {
    @Test public void stripsTrackingAndRecognizesSharedText() {
        String id = "BV172sU6YEoH";
        assertEquals(id, Bilibili.extract("合集 https://www.bilibili.com/video/" + id + "/?p=2&spm_id_from=abc"));
        assertEquals(id, Bilibili.extract(id));
        assertEquals("https://b23.tv/abc", Bilibili.extract("分享 https://b23.tv/abc?x=1"));
        assertNull(Bilibili.extract("https://example.org/video/" + id));
        assertNull(Bilibili.extract("https://b23.tv.example.org/abc"));
    }

    @Test public void preservesPageOrderAndLargeContentIds() throws Exception {
        JSONObject video = new JSONObject("{pages:[{cid:43705436488,part:'光辉岁月'},"
                + "{cid:43705698513,part:'最佳损友'}]}");
        var songs = Bilibili.tracks("BV172sU6YEoH", video);
        assertEquals(2, songs.size());
        assertEquals("光辉岁月", songs.get(0).mediaMetadata.title);
        assertEquals("bili://video/BV172sU6YEoH/43705698513", songs.get(1).mediaId);
    }

    @Test public void searchKeepsFirstValidVideoPerIdAndDecodesHighlights() throws Exception {
        JSONObject data = new JSONObject("{result:[null,42,"
                + "{type:'article',bvid:'BV1000000000',title:'专栏'},"
                + "{bvid:'invalid',title:'缺少编号'},"
                + "{bvid:'BV1000000001',title:null},"
                + "{type:'video',bvid:'BV1000000001',title:' <em class=\"keyword\">示例</em>&nbsp;&amp; 测试 ',"
                + "author:'<em>作者</em>甲',duration:'03:45'},"
                + "{bvid:'BV1000000001',title:'重复条目'},"
                + "{bvid:'BV1000000002',title:'第二条',author:null}]}");
        var results = Bilibili.searchResults(data);
        assertEquals(2, results.size());
        assertEquals("BV1000000001", results.get(0).id);
        assertEquals("示例 & 测试", results.get(0).title);
        assertEquals("作者甲", results.get(0).author);
        assertEquals("03:45", results.get(0).duration);
        assertEquals("第二条", results.get(1).title);
        assertEquals("", results.get(1).author);
        assertEquals("", results.get(1).duration);
    }

    @Test public void emptySearchPagesAreDistinctFromBrokenResponses() throws Exception {
        assertTrue(Bilibili.searchResults(new JSONObject("{result:[]}")).isEmpty());
        assertTrue(Bilibili.searchResults(new JSONObject("{numResults:0,result:null}")).isEmpty());
        assertThrows(JSONException.class, () -> Bilibili.searchResults(new JSONObject()));
        assertThrows(JSONException.class, () -> Bilibili.searchResults(new JSONObject("{result:[{}]}")));
    }

    @Test public void rejectsInvalidSearchBeforeNetworkAccess() {
        assertThrows(IOException.class, () -> Bilibili.search(null, 1));
        assertThrows(IOException.class, () -> Bilibili.search(" \t　 ", 1));
        assertThrows(IOException.class, () -> Bilibili.search("(!) *", 1));
        assertThrows(IOException.class, () -> Bilibili.search("示例", 0));
    }

    @Test public void searchKeywordIsEncodedAsOneQueryValue() {
        Map<String, String> params = new TreeMap<>();
        params.put("keyword", "中 &+?=!'()*");
        params.put("page", "2");
        assertTrue(Bilibili.signedQuery(params, "test").startsWith(
                "keyword=%E4%B8%AD%20%26%2B%3F%3D&page=2&w_rid="));
    }

    @Test public void usesHighestAacAndRetainsBackupInOrder() throws Exception {
        JSONArray audio = new JSONArray("[{codecs:'mp4a.40.2',bandwidth:100,baseUrl:'https://a/low'},"
                + "{codecs:'mp4a.40.2',bandwidth:200,base_url:'https://a/high',"
                + "backup_url:['https://a/high','https://b/high']},"
                + "{codecs:'flac',bandwidth:400,baseUrl:'https://a/other'}]");
        var urls = Bilibili.audioUrls(audio);
        assertEquals(3, urls.size());
        assertEquals("https://a/high", urls.get(0).toString());
        assertEquals("https://b/high", urls.get(1).toString());
        assertEquals("https://a/low", urls.get(2).toString());
    }

    @Test public void signsPlayUrlsWithWbi() {
        String mixin = Bilibili.mixinKey("7cd084941338484aae1ad9425b84077c",
                "4932caff0ff746eab6f01bf08b70ac45");
        assertEquals("ea1db124af3c7062474693fa704f4ff8", mixin);
        Map<String, String> params = new TreeMap<>();
        params.put("bvid", "BV172sU6YEoH");
        params.put("cid", "43705698513");
        params.put("fnval", "16");
        params.put("fnver", "0");
        params.put("fourk", "1");
        params.put("wts", "1700000000");
        assertEquals("bvid=BV172sU6YEoH&cid=43705698513&fnval=16&fnver=0&fourk=1&wts=1700000000"
                        + "&w_rid=b21198882eaa9012d169bd6a013f887c",
                Bilibili.signedQuery(params, mixin));
    }
}
