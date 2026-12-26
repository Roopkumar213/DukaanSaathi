package in.dukaansaathi.shop;

import android.content.Context;
import android.print.PrintAttributes;
import android.print.PrintManager;
import com.getcapacitor.Plugin;
import com.getcapacitor.PluginCall;
import com.getcapacitor.PluginMethod;
import com.getcapacitor.annotation.CapacitorPlugin;

@CapacitorPlugin(name = "ReceiptPrinter")
public class ReceiptPrinter extends Plugin {
    @PluginMethod
    public void print(PluginCall call) {
        getActivity().runOnUiThread(() -> {
            try {
                PrintManager manager = (PrintManager) getActivity().getSystemService(Context.PRINT_SERVICE);
                String name = "DukaanSaathi bill";
                manager.print(name, getBridge().getWebView().createPrintDocumentAdapter(name),
                    new PrintAttributes.Builder().build());
                call.resolve();
            } catch (RuntimeException unavailable) {
                call.reject("Printing unavailable", unavailable);
            }
        });
    }
}
