"""Check the actual server speech gate offline, using the exact cached Phase 5C replays."""
from pathlib import Path
import struct, sys
import subprocess
import tempfile
import voice5c as voice

probe = """
package com.dukaanai.backend.websocket;
import java.io.DataInputStream;
class GateCheck {
    public static void main(String[] args) throws Exception {
        var input = new DataInputStream(System.in);
        for (String group : args) {
            int rejected=0;
            int total=input.readInt();
            for (int i=0;i<total;i++) {
                int size=input.readInt();
                var gate=new SpeechFilter();
                while (size>0) {
                    int n=Math.min(3200,size);
                    byte[] packet=input.readNBytes(n);
                    if (packet.length!=n) throw new java.io.EOFException();
                    gate.process(packet);
                    size-=n;
                }
                if (gate.backgroundOnly()) rejected++;
            }
            System.out.printf("%s: %d/%d rejected%n",group,rejected,total);
            if (!group.startsWith("background") && rejected!=0) throw new AssertionError("speech rejected");
        }
    }
}
"""

if __name__=='__main__':
    noise=voice.noise()
    clips=bytearray()
    for level in (None,5,'background'):
        clips.extend(struct.pack('>i',len(voice.selected)))
        for i,r in enumerate(voice.selected):
            s=voice.samples((voice.cache/(r['id']+'.wav')).read_bytes())
            n=noise[i*144000:i*144000+len(s)]
            pcm=voice.mix(n,n,None) if level=='background' else voice.mix(s,n,level)
            clips.extend(struct.pack('>i',len(pcm))+pcm)
    # Distinct two-second sections of the same cafeteria recording, outside the first 144 s.
    clips.extend(struct.pack('>i',16))
    for i in range(16):
        start=(144+i*2)*16000
        segment=noise[start:start+32000]
        assert len(segment)==32000
        pcm=voice.mix(segment,segment,None)
        clips.extend(struct.pack('>i',len(pcm))+pcm)
    with tempfile.TemporaryDirectory() as workspace:
        gate=voice.tmp.parent/'backend/src/main/java/com/dukaanai/backend/websocket/SpeechFilter.java'
        if '--baseline' in sys.argv:
            # Restore the 5D final threshold on the same filter. The 5D replay jar predates the offline gate.
            original=gate.read_text(encoding='utf8')
            assert original.count('2.25*levels[frames/4]')==1
            gate=Path(workspace)/'SpeechFilter.java'
            gate.write_text(original.replace('2.25*levels[frames/4]','2*levels[frames/4]'),encoding='utf8')
        source=Path(workspace)/'GateCheck.java'
        source.write_text(probe,encoding='utf8')
        subprocess.run(['javac','-encoding','UTF-8','-d',workspace,str(gate),str(source)],check=True)
        subprocess.run(['java','-cp',workspace,'com.dukaanai.backend.websocket.GateCheck',
                        'clean','mixed','background','background-heldout'],input=clips,check=True)
