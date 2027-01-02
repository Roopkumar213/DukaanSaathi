// Run after the frontend build. No traffic leaves this isolated browser context.
const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const path = require('node:path');
const fs = require('node:fs');
const root = process.env.WAKE_DIST || path.resolve(__dirname, '../Frontend/dist');

(async () => {
  const browser = await chromium.launch({headless: true});
  try {
    const page = await browser.newPage({serviceWorkers:'block'});
    page.setDefaultTimeout(6000);
    const failures=[];
    page.on('pageerror',e=>failures.push(e.message));
    await page.route('**/*',route=>{
      const url = new URL(route.request().url());
      if(url.origin!=='http://review.invalid' && !url.pathname.startsWith('/api/')) return route.abort();
      if(url.pathname==='/replay') return route.fulfill({path:path.resolve(__dirname,'../docs/review-demo.html')});
      if(url.pathname.startsWith('/api/')) return route.fulfill({headers:{'Access-Control-Allow-Origin':'*','Access-Control-Allow-Headers':'*','Access-Control-Allow-Methods':'GET,OPTIONS'},json:url.pathname.endsWith('/auth/me')?
        {id:'1',shopId:'test',shopName:'Review',fullName:'Owner',email:'review@example.invalid'}:[]});
      const file=path.resolve(root,'.'+(url.pathname==='/'?'/index.html':url.pathname));
      return file.startsWith(root+path.sep) && fs.existsSync(file) ? route.fulfill({path:file}) : route.abort();
    });
    let channel;
    const turns=[];
    await page.routeWebSocket(/.*/,ws=>{
      channel=ws;
      ws.onMessage(raw=>{
        const msg=JSON.parse(raw);
        if(msg.type!=='text_query') return;
        turns.push(msg.turn);
        if(turns.length<=2) ws.send(JSON.stringify({type:'reply',turn:msg.turn,spokenReply:turns.length===1?'First quote ₹100':'New quote ₹150'}));
      });
      ws.send(JSON.stringify({type:'session_ready',turnProtocol:1}));
    });
    await page.goto('http://review.invalid/replay');
    for(let i=1;i<=7;i++){
      assert.match(await page.locator('article:visible').innerText(),new RegExp(i+' / 7'));
      await page.locator('#next').click();
    }
    console.log('Replay passed');
    await page.addInitScript(()=>localStorage.setItem('dukaanai_token','offline-test'));
    await page.goto('http://review.invalid/');
    if(process.env.WAKE_AUDIO){
      await page.evaluate(()=>{
        window.tracks=[]
        const NativeAudioContext=window.AudioContext
        window.AudioContext=class extends NativeAudioContext{
          constructor(options){super(options);window.ctx=this}
        }
        Object.defineProperty(navigator,'mediaDevices',{value:{getUserMedia:async()=>{
          const dest=window.ctx.createMediaStreamDestination()
          window.dest=dest
          window.tracks.push(...dest.stream.getAudioTracks())
          return dest.stream
        }}})
      })
      const say=async name=>{
        const bytes=fs.readFileSync(path.join(process.env.WAKE_AUDIO,name+'.raw'))
        await page.evaluate(async encoded=>{
          const pcm=new Int16Array(Uint8Array.from(atob(encoded),s=>s.charCodeAt(0)).buffer)
          const buffer=new Float32Array(pcm.length+16000)
          buffer.set(Float32Array.from(pcm,v=>v/32768))
          const ctx=window.ctx
          const source=ctx.createBufferSource()
          source.buffer=ctx.createBuffer(1,buffer.length,16000)
          source.buffer.copyToChannel(buffer,0)
          source.connect(window.dest)
          source.start()
          await new Promise(resolve=>setTimeout(resolve,buffer.length/16+150))
        },bytes.toString('base64'))
      }
      const go=label=>page.getByText(label,{exact:true}).first().click()
      await go('Settings')
      await go('Set up voice wake-up')
      await page.getByText('Say “Mitra”',{exact:true}).waitFor()
      for(const word of ['-1-Mitra','1-Mitra','-1-Hey Mitra','1-Hey Mitra'])await say(word)
      const indicator=page.getByText(/Mic on · Listening/)
      await indicator.waitFor()
      await go('Overview')
      await say('0-Mira')
      await indicator.waitFor()
      for(const word of ['0-Hey Mitra','2-Mitra']){
        await say(word)
        await page.getByRole('button',{name:'Stop conversation'}).waitFor()
        await page.waitForFunction(()=>window.tracks.filter(t=>t.readyState==="live").length===1)
        if(word==='2-Mitra'){
          await page.getByRole('button',{name:'Stop conversation'}).click()
          await page.getByLabel('Type a shop question or command').fill('How much for 2 kg rice?')
          await go('Send')
          await page.locator('.chat-answer span').filter({hasText:'Mitra'}).first().waitFor()
        }
        await go('Overview')
        await indicator.waitFor()
      }
      await go('Turn off')
      await page.waitForFunction(()=>window.tracks.every(t=>t.readyState==="ended"))
      await go('Settings')
      await go('Delete patterns')
      await page.getByText('Set up voice wake-up',{exact:true}).waitFor()
      assert.deepEqual(failures,[])
      console.log('Wake enrollment, near miss, both phrases, assistant mic, disable and deletion passed')
      return
    }
    await page.getByText('AI Assistant',{exact:true}).first().click();
    const send=async text=>{
      await page.getByLabel('Type a shop question or command').fill(text);
      await page.getByRole('button',{name:'Send',exact:true}).click();
    };
    await send('Price of 2 kg rice?');
    await page.getByText('First quote ₹100',{exact:false}).first().waitFor();
    await send('And what about 3 kg?');
    await page.getByText('New quote ₹150',{exact:false}).first().waitFor();
    assert.ok(turns[1]>turns[0]);
    channel.send(JSON.stringify({type:'reply',turn:turns[0],spokenReply:'STALE_RESPONSE'}));
    channel.send(JSON.stringify({type:'error',turn:turns[0],message:'STALE_ERROR'}));
    await page.waitForTimeout(200);
    assert.doesNotMatch(await page.locator('body').innerText(),/STALE_/);
    console.log('Delayed reply and error discarded');
    await send('Silence');
    await page.getByText(/request timed out/i).first().waitFor({timeout:26000});
    assert.equal(turns.length,3);
    assert.deepEqual(failures,[]);
    console.log('Timeout without replay passed');
  } finally { await browser.close(); }
})().catch(e=>{console.error(e); process.exitCode=1});
