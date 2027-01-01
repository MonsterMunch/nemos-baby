package ie.dory.pocket;

import android.content.Context;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import androidx.test.platform.app.InstrumentationRegistry;
import org.junit.Test;
import org.junit.runner.RunWith;
import static org.junit.Assert.*;
import org.json.JSONArray;
import org.json.JSONObject;
import java.security.KeyStore;
import java.util.UUID;

/** Runs against Android Keystore and real Android SQLite, not JVM mocks. */
@RunWith(AndroidJUnit4.class)
public final class VaultRegressionTest {
    private JSONObject record(String id, boolean meeting) throws Exception {
        JSONObject data = new JSONObject().put("id",id).put("title","Regression fixture")
                .put("updated",System.currentTimeMillis());
        if (meeting) return data.put("transcript","Synthetic meeting").put("complete",true);
        return data.put("messages",new JSONArray()).put("draft","Synthetic draft")
                .put("draftScreenshot","synthetic attachment");
    }

    private void exercise(boolean meeting) throws Exception {
        Context context=InstrumentationRegistry.getInstrumentation().getTargetContext();
        ChatVault vault=ChatVault.isolatedAcceptance(context,meeting);
        vault.load();
        LocalDocuments library=LocalDocuments.isolatedAcceptance(context);
        int before=library.count(); // Exercises PRAGMA + HMAC + schema on real Android.
        String first=UUID.randomUUID().toString(), second=UUID.randomUUID().toString();
        String origin=(meeting?"meeting:":"chat:")+first;
        String alias="orak.qa."+(meeting?"nemo.meeting.v1.":"nemo.chat.v1.")+first;
        String part="fixture";
        String derived=UUID.nameUUIDFromBytes(("nemo-knowledge:"+origin+":"+part)
                .getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();
        try {
            vault.save(record(second,meeting),false);
            vault.save(record(first,meeting),!meeting);
            library.importKnowledgeEntry(origin,part,"Regression fixture","Synthetic searchable fixture","");
            assertEquals(before+1,LocalDocuments.isolatedAcceptance(context).count());
            assertNotNull(library.detail(derived));
            library.deleteOrigin(origin);
            assertTrue(vault.delete(first));
            assertTrue(vault.delete(first)); // Retry must be idempotent.
            ChatVault reopened=ChatVault.isolatedAcceptance(context,meeting);
            assertNull(reopened.read(first));
            assertNotNull(reopened.read(second));
            JSONArray records=reopened.load();
            for(int i=0;i<records.length();i++)assertFalse(first.equals(records.getJSONObject(i).getString("id")));
            KeyStore keys=KeyStore.getInstance("AndroidKeyStore");keys.load(null);
            assertFalse(keys.containsAlias(alias));
            assertNull(LocalDocuments.isolatedAcceptance(context).detail(derived));
            assertEquals(before,LocalDocuments.isolatedAcceptance(context).count());
        } finally {
            library.deleteOrigin(origin);
            vault.delete(first);vault.delete(second);
        }
    }

    @Test public void testChatAndDerivedEntriesDeletedAcrossReopen() throws Exception {exercise(false);}
    @Test public void testMeetingAndDerivedEntriesDeletedAcrossReopen() throws Exception {exercise(true);}
}
