package pt.editor.tiktok;
import android.app.Activity;
import android.content.ContentValues;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.provider.MediaStore;
import android.util.Base64;
import androidx.activity.result.ActivityResult;
import androidx.core.content.ContextCompat;
import com.getcapacitor.*;
import com.getcapacitor.annotation.*;
import java.io.OutputStream;

@CapacitorPlugin(name = "Export", permissions = { @Permission(alias = "notif", strings = { "android.permission.POST_NOTIFICATIONS" }) })
public class ExportPlugin extends Plugin {
  @PluginMethod public void pick(PluginCall call) {
    Intent i = new Intent(Intent.ACTION_OPEN_DOCUMENT);
    i.addCategory(Intent.CATEGORY_OPENABLE); i.setType("*/*");
    i.putExtra(Intent.EXTRA_MIME_TYPES, new String[] { "image/*", "video/*" });
    startActivityForResult(call, i, "picked");
  }
  @ActivityCallback private void picked(PluginCall call, ActivityResult r) {
    if (r.getResultCode() != Activity.RESULT_OK || r.getData() == null) { call.reject("cancelado"); return; }
    Uri u = r.getData().getData();
    try { getContext().getContentResolver().takePersistableUriPermission(u, Intent.FLAG_GRANT_READ_URI_PERMISSION); } catch (Exception e) {}
    JSObject o = new JSObject(); o.put("uri", u.toString()); o.put("mime", getContext().getContentResolver().getType(u)); call.resolve(o);
  }
  @PluginMethod public void exportVideo(PluginCall call) {
    if (Build.VERSION.SDK_INT >= 33 && getPermissionState("notif") != PermissionState.GRANTED) { requestPermissionForAlias("notif", call, "notifDone"); return; }
    start(call);
  }
  @PermissionCallback private void notifDone(PluginCall call) { start(call); }
  private void start(PluginCall call) {
    Intent s = new Intent(getContext(), ExportService.class);
    s.putExtra("job", call.getData().toString());
    ContextCompat.startForegroundService(getContext(), s); call.resolve();
  }
  @PluginMethod public void savePhoto(PluginCall call) {
    try {
      byte[] d = Base64.decode(call.getString("data"), Base64.DEFAULT);
      ContentValues v = new ContentValues();
      v.put(MediaStore.Images.Media.DISPLAY_NAME, "tiktok_" + System.currentTimeMillis() + ".png");
      v.put(MediaStore.Images.Media.MIME_TYPE, "image/png");
      if (Build.VERSION.SDK_INT >= 29) v.put(MediaStore.Images.Media.RELATIVE_PATH, "Pictures/EditorTikTok");
      Uri u = getContext().getContentResolver().insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, v);
      try (OutputStream os = getContext().getContentResolver().openOutputStream(u)) { os.write(d); }
      call.resolve();
    } catch (Exception e) { call.reject(e.getMessage()); }
  }
}
