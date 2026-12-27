package com.dukaanai.backend.websocket;

/** One state per utterance, 16 kHz signed little-endian PCM. */
final class SpeechFilter {
    private double last, high, gain = 1;
    private int count, voiced;
    private final double[] levels = new double[28*50]; // 28 s maximum, 20 ms frames
    private int frames;
    private double energy, min = Double.MAX_VALUE, max;

    void process(byte[] pcm) {
        for (int i=0;i<pcm.length;i+=2) {
            int x=(pcm[i]&255) | (pcm[i+1]<<8);
            // Remove DC and low frequency rumble below roughly 80 Hz.
            high = 0.97*(high+x-last);
            last=x;
            energy += high*high;
            if (++count % 320 == 0) {
                double rms=Math.sqrt(energy/320);
                energy=0;
                // Exclude the first 20 ms while the high-pass filter settles.
                if (count>320) {
                    if (frames<levels.length) levels[frames++]=rms;
                    min=Math.min(min,rms);
                    max=Math.max(max,rms);
                }
                if (rms>100) voiced++;
                gain=rms<80 ? 0.45 : 1;
            }
            int y=(int)Math.max(-32768,Math.min(32767,high*gain));
            pcm[i]=(byte)y;
            pcm[i+1]=(byte)(y>>8);
        }
    }

    boolean backgroundOnly() {
        if (count<8000) return false;
        if (voiced<4 || max<min*1.12) return true;
        if (frames<50) return false;
        // A steady crowd with isolated clinks can have loud peaks. Compare sustained
        // levels instead. Require ~7 dB of separation for a foreground utterance.
        java.util.Arrays.sort(levels,0,frames);
        // A quiet lead-in followed by sustained speech is a valid onset even on short clips.
        if (levels[frames/10]<80 && levels[frames/2]>320) return false;
        return levels[frames*95/100] < 2.25*levels[frames/4];
    }
}
