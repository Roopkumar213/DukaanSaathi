package com.dukaanai.backend.websocket;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class SpeechFilterTest {
    private static byte[] wave(double hz) {
        var bytes=new byte[32000];
        for(int i=0;i<16000;i++){
            int x=(int)(3000*Math.sin(2*Math.PI*i*hz/16000));
            bytes[i*2]=(byte)x;
            bytes[i*2+1]=(byte)(x>>8);
        }
        return bytes;
    }

    @Test void rejectsSilenceAndSteadyHumButAllowsShortInput() {
        var filter=new SpeechFilter();
        filter.process(new byte[4096]);
        assertFalse(filter.backgroundOnly());
        filter.process(new byte[32000]);
        assertTrue(filter.backgroundOnly());
        var hum=new SpeechFilter();
        hum.process(wave(50));
        assertTrue(hum.backgroundOnly());
    }

    @Test void changesInLoudnessSurviveAcrossPackets() {
        var filter=new SpeechFilter();
        filter.process(new byte[6400]);
        var tone=wave(440);
        filter.process(tone);
        assertFalse(filter.backgroundOnly());
    }

    @Test void briefSpikeDoesNotTurnSteadyBackgroundIntoSpeech() {
        var filter=new SpeechFilter();
        var noise=wave(440);
        for(int i=6400;i<7040;i+=2) {
            noise[i]=0;
            noise[i+1]=(byte)((i%4==0)?80:-80);
        }
        filter.process(noise);
        filter.process(wave(440));
        assertTrue(filter.backgroundOnly());
    }
}
