package cn.tide.player;

import org.json.JSONArray;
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
}
