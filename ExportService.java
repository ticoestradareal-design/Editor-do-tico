package pt.editor.tiktok;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.ContentValues;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Matrix;
import android.net.Uri;
import android.os.Build;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.provider.MediaStore;
import android.util.Base64;
import androidx.core.app.NotificationCompat;
import androidx.core.app.ServiceCompat;
import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MimeTypes;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.effect.BitmapOverlay;
import androidx.media3.effect.Brightness;
import androidx.media3.effect.Contrast;
import androidx.media3.effect.HslAdjustment;
import androidx.media3.effect.MatrixTransformation;
import androidx.media3.effect.OverlayEffect;
import androidx.media3.effect.Presentation;
import androidx.media3.effect.RgbFilter;
import androidx.media3.effect.ScaleAndRotateTransformation;
import androidx.media3.effect.TextureOverlay;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.Transformer;
import com.google.common.collect.ImmutableList;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.*;
import java.util.ArrayList;
import java.util.List;

@UnstableApi
public class ExportService extends Service {
  static final String CH = "export";
  NotificationManager nm; final Handler h = new Handler(Looper.getMainLooper()); Transformer tr; File out;

  @Override public IBinder onBind(Intent i) { return null; }

  @Override public int onStartCommand(Intent intent, int flags, int id) {
    nm = getSystemService(NotificationManager.class);
    if (Build.VERSION.SDK_INT >= 26) nm.createNotificationChannel(new NotificationChannel(CH, "Exportação", NotificationManager.IMPORTANCE_LOW));
    int type = Build.VERSION.SDK_INT >= 35 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING : Build.VERSION.SDK_INT >= 29 ? ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC : 0;
    ServiceCompat.startForeground(this, 1, note("A preparar…", 0, true), type);
    try { run(new JSONObject(intent.getStringExtra("job"))); } catch (Exception e) { done("Erro: " + e.getMessage()); }
    return START_NOT_STICKY;
  }

  Notification note(String t, int p, boolean ongoing) {
    return new NotificationCompat.Builder(this, CH).setSmallIcon(android.R.drawable.stat_sys_download)
      .setContentTitle("Editor TikTok").setContentText(t).setProgress(ongoing ? 100 : 0, p, false)
      .setOngoing(ongoing).setOnlyAlertOnce(true).build();
  }

  static double[] at(double[][] K, long t) {
    if (t <= K[0][0]) return K[0];
    for (int i = 1; i < K.length; i++) {
      double[] a = K[i - 1], b = K[i];
      if (t <= b[0]) { double k = (t - a[0]) / (b[0] - a[0]), q = k * k * (3 - 2 * k);
        return new double[] { t, a[1] + (b[1] - a[1]) * q, a[2] + (b[2] - a[2]) * q, a[3] + (b[3] - a[3]) * q }; }
    }
    return K[K.length - 1];
  }

  void run(JSONObject j) throws Exception {
    long s = (long) (j.getDouble("start") * 1000), e = (long) (j.getDouble("end") * 1000);
    MediaItem mi = new MediaItem.Builder().setUri(Uri.parse(j.getString("uri")))
      .setClippingConfiguration(new MediaItem.ClippingConfiguration.Builder().setStartPositionMs(s).setEndPositionMs(e).build()).build();
    List<Effect> fx = new ArrayList<>();
    int rot = j.getInt("rot"); boolean flip = j.getBoolean("flip");
    if (rot != 0 || flip) fx.add(new ScaleAndRotateTransformation.Builder().setRotationDegrees((360 - rot) % 360).setScale(flip ? -1 : 1, 1).build());
    fx.add(Presentation.createForWidthAndHeight(1080, 1920, "cover".equals(j.getString("fit")) ? Presentation.LAYOUT_SCALE_TO_FIT_WITH_CROP : Presentation.LAYOUT_SCALE_TO_FIT));
    JSONArray k = j.getJSONArray("keys"); final double[][] K = new double[k.length()][];
    for (int i = 0; i < k.length(); i++) { JSONObject o = k.getJSONObject(i);
      K[i] = new double[] { o.getDouble("t") * 1e6, o.getDouble("z"), o.getDouble("px"), o.getDouble("py") }; }
    fx.add((MatrixTransformation) us -> { double[] v = at(K, us); Matrix m = new Matrix();
      m.postScale((float) v[1], (float) v[1]); m.postTranslate((float) v[2], (float) -v[3]); return m; });
    double b = (j.getDouble("b") - 100) / 100, c = (j.getDouble("c") - 100) / 100, sa = j.getDouble("s") - 100;
    if (b != 0) fx.add(new Brightness((float) b));
    if (c != 0) fx.add(new Contrast((float) c));
    if (sa != 0) fx.add(new HslAdjustment.Builder().adjustSaturation((float) sa).build());
    if (j.getBoolean("gray")) fx.add(RgbFilter.createGrayscaleFilter());
    String t = j.optString("text");
    if (!t.isEmpty()) { byte[] d = Base64.decode(t, Base64.DEFAULT); Bitmap bm = BitmapFactory.decodeByteArray(d, 0, d.length);
      fx.add(new OverlayEffect(ImmutableList.<TextureOverlay>of(BitmapOverlay.createStaticBitmapOverlay(bm)))); }
    EditedMediaItem em = new EditedMediaItem.Builder(mi).setRemoveAudio(j.getBoolean("mute"))
      .setEffects(new Effects(ImmutableList.<AudioProcessor>of(), fx)).build();
    out = new File(getCacheDir(), "out.mp4"); out.delete();
    tr = new Transformer.Builder(this).setVideoMimeType(MimeTypes.VIDEO_H264).addListener(new Transformer.Listener() {
      @Override public void onCompleted(Composition cp, ExportResult r) {
        try { save(); done("Vídeo guardado na galeria ✓"); } catch (Exception ex) { done("Erro ao guardar: " + ex.getMessage()); } }
      @Override public void onError(Composition cp, ExportResult r, ExportException ex) { done("Erro: " + ex.getMessage()); }
    }).build();
    tr.start(em, out.getAbsolutePath());
    h.post(tick);
  }

  final Runnable tick = new Runnable() { public void run() {
    if (tr == null) return; ProgressHolder p = new ProgressHolder();
    if (tr.getProgress(p) == Transformer.PROGRESS_STATE_AVAILABLE) nm.notify(1, note("A guardar… " + p.progress + "%", p.progress, true));
    h.postDelayed(this, 500); } };

  void save() throws IOException {
    ContentValues v = new ContentValues();
    v.put(MediaStore.Video.Media.DISPLAY_NAME, "tiktok_" + System.currentTimeMillis() + ".mp4");
    v.put(MediaStore.Video.Media.MIME_TYPE, "video/mp4");
    if (Build.VERSION.SDK_INT >= 29) v.put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/EditorTikTok");
    Uri u = getContentResolver().insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, v);
    try (InputStream in = new FileInputStream(out); OutputStream os = getContentResolver().openOutputStream(u)) {
      byte[] buf = new byte[65536]; int r; while ((r = in.read(buf)) > 0) os.write(buf, 0, r); }
    out.delete();
  }

  void done(String msg) {
    tr = null; h.removeCallbacks(tick);
    ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE);
    nm.notify(2, note(msg, 0, false)); stopSelf();
  }
}
