package pt.editor.tiktok;
import android.os.Bundle;
import com.getcapacitor.BridgeActivity;
public class MainActivity extends BridgeActivity {
  @Override public void onCreate(Bundle b) { registerPlugin(ExportPlugin.class); super.onCreate(b); }
}
