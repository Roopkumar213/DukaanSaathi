package in.dukaansaathi.shop;

import com.getcapacitor.BridgeActivity;

import android.os.Bundle;
public class MainActivity extends BridgeActivity {
    @Override
    public void onCreate(Bundle state) {
        registerPlugin(ReceiptPrinter.class);
        super.onCreate(state);
        // Capacitor SystemBars already applies system and IME insets to the decor view.
        // Padding the content view too leaves a keyboard-sized blank area above the IME.
    }
}
