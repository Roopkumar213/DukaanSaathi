import { acceptsTurn } from './turnGate';
import { API_BASE_URL } from '../api/client';
import { useState, useEffect, useRef, useCallback } from 'react';
import { useAuth } from '../context/AuthContext';
import { aiApi, type ConversationTurn, type HistoryReader, type HistoryPage } from '../api/aiApi';

export type VoiceState =
  | 'DISCONNECTED'
  | 'CONNECTING'
  | 'READY'
  | 'LISTENING'
  | 'PROCESSING'
  | 'SPEAKING'
  | 'CONFIRMATION_REQUIRED'
  | 'ERROR';

export interface PendingSaleItem {
  productId: string;
  productName: string;
  quantity: number;
  unit: string;
  unitPrice: number;
  subtotal: number;
  availableStock: number;
}

export interface PendingSaleDraftData {
  selectedMode?: string;
  selectedAmount?: number;
  draftId: string;
  customerName: string;
  items: PendingSaleItem[];
  totalAmount: number;
  amountPaid: number | null;
  amountCredit: number | null;
  paymentMode: string;
  verificationStatus: string;
  verificationNotes?: string;
}

export type AssistantResult =
  | { kind: 'purchase'; budget: number }
  | { kind: 'closing'; summary: import('../components/ShopDecisions').Summary }
  | { kind: 'navigate'; page: 'inventory' }
  | { kind: 'repayment'; ready: boolean }
  | { kind: 'repayment_saved' }
  | { kind: 'report'; count: number; total: number; received: number; due: number;
      top: {name: string; sales: number}[]; lowCount: number; low: string[] }
  | { kind: 'stock'; draft: {id: string; name: string; quantity: number; unit: string;
      price: number | null; previousPrice: number | null} }
  | { kind: 'stock_saved'; product: {name: string; quantity: number; unit: string; price: number} }
  | { kind: 'payment'; mode: string; paid: number }
  | { kind: 'bill'; bill: import('../api/salesApi').SaleResponse };

export interface VoiceSessionHook {
  readHistory?: HistoryReader;
  turns: ConversationTurn[];
  historyUnavailable: boolean;
  result: AssistantResult | null;
  decideStock: (id: string, confirm: boolean) => void;
  energy: {current:number};
  playbackLevel:()=>number;
  state: VoiceState;
  transcript: string;
  spokenReply: string;
  replyPreview: string;
  pendingSale: PendingSaleDraftData | null;
  saleSuccessMessage: string | null;
  errorMessage: string | null;
  isMuted: boolean;
  shopVocabulary: string[];
  connect: () => void;
  disconnect: () => void;
  startListening: (language?: string) => Promise<void>;
  reviewSpeech: string;
  continuous: boolean;
  endSession: () => void;
  stopListening: () => void;
  sendTextCommand: (text: string, language?: string) => Promise<void>;
  editLine: (draftId:string,index:number,quantity:string) => void;
  editPayment: (draftId: string, mode: string, amount: string) => void;
  confirmSale: (draftId: string, paymentMode?: string, amount?: number) => void;
  cancelSale: (draftId: string) => void;
  interruptSpeaking: () => void;
}

export function useVoiceSession(handsFree = false): VoiceSessionHook {
  const [historySocket, setHistorySocket] = useState<WebSocket | null>(null);
  const requests = useRef(new Map<number, (page?: HistoryPage) => void>());
  const serial = useRef(0);
  const pendingQuestion = useRef('');
  const readHistory = useCallback<HistoryReader>((date, before) => new Promise((resolve, reject) => {
    if (!historySocket || historySocket.readyState !== WebSocket.OPEN) return reject(new Error('Disconnected'));
    const requestId = ++serial.current;
    const timeout = window.setTimeout(() => finish(), 5000);
    function finish(page?: HistoryPage) {
      window.clearTimeout(timeout);
      requests.current.delete(requestId);
      if (page && Array.isArray(page.turns)) resolve(page);
      else reject(new Error('History unavailable'));
    }
    requests.current.set(requestId, finish);
    historySocket.send(JSON.stringify({type: 'history_request', requestId, date, before}));
  }), [historySocket]);
  useEffect(() => {
    const pending = requests.current;
    return () => pending.forEach(finish => finish());
  }, [historySocket]);

  const [turns, setTurns] = useState<ConversationTurn[]>([]);
  const [historyUnavailable, setHistoryUnavailable] = useState(false);
  const rememberTemporary = useCallback((question: string, answer: string, voice: boolean) => {
    setHistoryUnavailable(true);
    if (!question || !answer) return;
    const time = Date.now();
    const day = new Intl.DateTimeFormat('sv-SE', {timeZone: 'Asia/Kolkata'}).format(time);
    const turn = {id: 'temporary-' + ++serial.current, day, time, question, answer, voice};
    setTurns(old => [...old, turn]);
  }, []);
  const [reviewSpeech,setReviewSpeech] = useState("");
  const [continuous, setContinuous] = useState(false);
  const enabled = useRef(false);
  const { token } = useAuth();
  const [result, setResult] = useState<AssistantResult | null>(null);
  const [state, setState] = useState<VoiceState>('DISCONNECTED');
  const [transcript, setTranscript] = useState<string>('');
  const [replyPreview, setReplyPreview] = useState("");
  const [spokenReply, setSpokenReply] = useState<string>('');
  const [pendingSale, setPendingSale] = useState<PendingSaleDraftData | null>(null);
  const [saleSuccessMessage, setSaleSuccessMessage] = useState<string | null>(null);
  const [errorMessage, setErrorMessage] = useState<string | null>(null);
  const [isMuted] = useState<boolean>(false);
  const [shopVocabulary, setShopVocabulary] = useState<string[]>([]);

  // Stable references to prevent circular re-render loops
  const tokenRef = useRef(token);
  tokenRef.current = token;
  const isMutedRef = useRef(isMuted);
  isMutedRef.current = isMuted;

  const wsRef = useRef<WebSocket | null>(null);
  const energy = useRef(0);
  const analyser=useRef<AnalyserNode|null>(null);
  const samples=useRef(new Uint8Array(256));
  const playbackLevel=useCallback(()=>{
    if(!analyser.current)return 0;
    analyser.current.getByteTimeDomainData(samples.current);
    const power=samples.current.reduce((sum,v)=>sum+((v-128)/128)**2,0);
    return Math.sqrt(power/samples.current.length)
  },[]);
  const audioContextRef = useRef<AudioContext | null>(null);
  const mediaStreamRef = useRef<MediaStream | null>(null);
  const processorRef = useRef<ScriptProcessorNode | null>(null);
  const generation = useRef(0);
  const expectAudio = useRef(false);
  const saving = useRef(false);
  const activeDraft = useRef<string | null>(null);
  const recordingLanguage = useRef('en');
  const recordingTimer = useRef<number | undefined>(undefined);
  const audioQueueRef = useRef<AudioBufferSourceNode[]>([]);
  const isConnectingRef = useRef<boolean>(false);

  const releaseMic = useCallback(() => {
    window.clearTimeout(recordingTimer.current);
    energy.current = 0;
    if (processorRef.current) {
      processorRef.current.disconnect();
      processorRef.current = null;
    }
    if (mediaStreamRef.current) {
      mediaStreamRef.current.getTracks().forEach((t) => t.stop());
      mediaStreamRef.current = null;
    }
  }, []);

  // Stop any currently playing audio buffers (Barge-in / Interruption)
  const interruptSpeaking = useCallback(() => {
    releaseMic();
    generation.current++;
    setReplyPreview('');
    pendingQuestion.current = '';
    expectAudio.current = false;
    while (audioQueueRef.current.length > 0) {
      const source = audioQueueRef.current.pop();
      try {
        source?.stop();
        source?.disconnect();
      } catch (_) {}
    }
    if (wsRef.current && wsRef.current.readyState === WebSocket.OPEN) {
      wsRef.current.send(JSON.stringify({ type: 'interrupt', cancelThrough: generation.current - 1 }));
    }
    setState(curr => curr === 'SPEAKING' || curr === 'LISTENING' ? 'READY' : curr);
  }, [releaseMic]);

  const disableLoop = useCallback(() => {
    enabled.current = false;
    setContinuous(false);
  }, []);

  const endSession = useCallback(() => {
    disableLoop();
    interruptSpeaking();
  }, [disableLoop, interruptSpeaking]);

  useEffect(() => {
    const onHide = () => {
      if (document.hidden && (enabled.current || mediaStreamRef.current)) endSession();
    };
    document.addEventListener('visibilitychange', onHide);
    return () => document.removeEventListener('visibilitychange', onHide);
  }, [endSession]);

  const disconnect = useCallback(() => {
    disableLoop();
    generation.current++;
    setReplyPreview('');
    pendingQuestion.current = '';
    expectAudio.current = false;
    releaseMic();
    while (audioQueueRef.current.length > 0) {
      const source = audioQueueRef.current.pop();
      try {
        source?.stop();
        source?.disconnect();
      } catch (_) {}
    }
    analyser.current?.disconnect();analyser.current=null;
    if (audioContextRef.current && audioContextRef.current.state !== 'closed') {
      audioContextRef.current.close().catch(() => {});
      audioContextRef.current = null;
    }
    if (wsRef.current) {
      const ws = wsRef.current;
      setHistorySocket(null);
      wsRef.current = null;
      ws.close();
    }
    isConnectingRef.current = false;
    setState('DISCONNECTED');
  }, [disableLoop, releaseMic]);

  const playBase64Audio = useCallback(async (base64: string) => {
    const turn = generation.current;
    try {
      const bytes = Uint8Array.from(atob(base64), c => c.charCodeAt(0));
      const ctx = audioContextRef.current;
      if (!ctx || ctx.state === 'closed') throw new Error('Audio context closed');
      const buffer = await ctx.decodeAudioData(bytes.buffer);
      if (generation.current !== turn) return;
      setState('SPEAKING');
      const source = ctx.createBufferSource();
      source.buffer = buffer;
      if(!analyser.current||analyser.current.context!==ctx){
        analyser.current?.disconnect();analyser.current=ctx.createAnalyser();analyser.current.fftSize=256;analyser.current.connect(ctx.destination);
      }
      source.connect(analyser.current);
      source.onended = () => {
        audioQueueRef.current = audioQueueRef.current.filter((s) => s !== source);
        if (turn !== generation.current) return;
        setState((curr) => (curr === 'SPEAKING' && audioQueueRef.current.length === 0 ? 'READY' : curr));
      };
      audioQueueRef.current.push(source);
      source.start();
    } catch (e) {
      if (turn === generation.current) setState(curr => curr === 'SPEAKING' ? 'READY' : curr);
    }
  }, []);

  const connect = useCallback(() => {
    const currentToken = tokenRef.current || localStorage.getItem('dukaanai_token');
    if (!currentToken) {
      setState('DISCONNECTED');
      setErrorMessage('Please log in to connect to the voice assistant.');
      return;
    }

    // Close and reset any prior WebSocket connection before connecting
    if (wsRef.current) {
      try {
        wsRef.current.onclose = null;
        wsRef.current.onerror = null;
        wsRef.current.close();
      } catch (_) {}
      setHistorySocket(null);
      wsRef.current = null;
    }

    isConnectingRef.current = true;
    setPendingSale(null);
    saving.current = false;
    setState('CONNECTING');
    setErrorMessage(null);

    try {
      const api = new URL(API_BASE_URL, window.location.origin);
      const explicit = import.meta.env.VITE_VOICE_WS_URL;
      const wsUrl = new URL(explicit || import.meta.env.VITE_WS_URL || '/ws/voice-assistant', api);
      if (!explicit) {
        const path = wsUrl.pathname.replace(/\/+$/, '');
        wsUrl.pathname = path.endsWith('/ws/voice-assistant') ? path : path + '/ws/voice-assistant';
      }
      if (wsUrl.protocol === 'https:') wsUrl.protocol = 'wss:';
      if (wsUrl.protocol === 'http:') wsUrl.protocol = 'ws:';
      wsUrl.searchParams.set('token', currentToken);

      const ws = new WebSocket(wsUrl);
      wsRef.current = ws;

      ws.onopen = () => {
        if (wsRef.current !== ws) return;
        isConnectingRef.current = false;
        setErrorMessage(null);
      };

      let correlated = false;
      ws.onmessage = (event) => {
        if (wsRef.current !== ws) return;
        try {
          const msg = JSON.parse(event.data);
          if (msg.type === 'session_ready') correlated = msg.turnProtocol === 1;
          if (!acceptsTurn(msg, generation.current, correlated)) return;
          if (msg.type === 'reply_preview') {
            if (typeof msg.text === 'string') setReplyPreview(msg.text);
            return;
          }
          if (msg.spokenReply || msg.turnRecord || msg.type === 'error' || msg.type === 'sale_cancelled')
            setReplyPreview('');
          if (msg.reviewSpeech) {
            disableLoop();
            expectAudio.current=false;
            setReviewSpeech(pendingQuestion.current);
            pendingQuestion.current="";
            setSpokenReply(msg.spokenReply);
            setState("READY");
            return;
          }
          if (msg.type === 'history_page') {
            requests.current.get(msg.requestId)?.(msg.page);
            return;
          }
          if (msg.type === 'transcript') pendingQuestion.current = msg.text;
          if (msg.turnRecord) setTurns(old => [...old, msg.turnRecord]);
          else if (msg.spokenReply && pendingQuestion.current)
            rememberTemporary(pendingQuestion.current, msg.spokenReply, expectAudio.current);
          if (msg.spokenReply || msg.turnRecord || msg.type === 'error') pendingQuestion.current = '';
          if (msg.historyUnavailable) setHistoryUnavailable(true);
          switch (msg.type) {
            case 'session_ready':
              if (msg.historySupported) setHistorySocket(ws);
              if (Array.isArray(msg.vocabulary)) {
                setShopVocabulary(msg.vocabulary);
              }
              setState('READY');
              break;

            case 'state':
              if (msg.state) {
                setState(msg.state as VoiceState);
              }
              break;

            case 'transcript_partial':
              if (processorRef.current && msg.turn === generation.current && msg.text) {
                setTranscript(msg.text);
              }
              break;

            case 'transcript':
              if (msg.text) {
                setTranscript(msg.text);
              }
              break;

            case 'confirmation_card':
              setResult(null);
              if (msg.data) {
                activeDraft.current = msg.data.draftId;
                setPendingSale(msg.data as PendingSaleDraftData);
                setState('CONFIRMATION_REQUIRED');
              }
              if (msg.spokenReply) {
                setSpokenReply(msg.spokenReply);
              }
              break;

            case 'reply':
              saving.current = false;
              setResult(['purchase', 'closing', 'report', 'stock', 'stock_saved', 'payment', 'navigate', 'repayment', 'repayment_saved'].includes(msg.data?.kind) ? msg.data : null);
              if (msg.spokenReply) {
                setSpokenReply(msg.spokenReply);
                setState(expectAudio.current ? 'SPEAKING' : 'READY');
              }
              break;

            case 'sale_finalized':
              setResult(msg.data?.bill ? {kind:'bill', bill:msg.data.bill} : null);
              saving.current = false;
              setErrorMessage(null);
              setPendingSale(null);
              setSaleSuccessMessage(msg.spokenReply || 'Sale recorded successfully.');
              setSpokenReply(msg.spokenReply || 'Sale recorded successfully.');
              setState('READY');
              break;

            case 'sale_cancelled':
              setResult(null);
              setSpokenReply('Sale cancelled. Nothing was saved.');
              setPendingSale(null);
              setState('READY');
              break;

            case 'error':
              if (['NO_SPEECH','AUDIO_LIMIT','VOICE_TIMEOUT','VOICE_UNAVAILABLE'].includes(msg.errorCode)) {
                setTranscript('');
                setErrorMessage('Speech recognition: ' + (msg.message || 'Please repeat the request.'));
                if (msg.errorCode === 'VOICE_UNAVAILABLE') disableLoop();
                setState('READY');
                break;
              }
              if (['INVALID_ARGUMENTS','MISSING_ARGUMENT','CLARIFY_PAYMENT'].includes(msg.errorCode)) {
                saving.current = false;
                setErrorMessage('Check request: ' + (msg.message || 'Please review the details.'));
                setState('READY');
                break;
              }
              disableLoop();
              if (msg.errorCode === 'NO_SPEECH' || msg.errorCode === 'AUDIO_LIMIT') setTranscript('');
              releaseMic();
              saving.current = false;
              if (!['CLARIFY_PAYMENT','NO_SPEECH','AUDIO_LIMIT','VOICE_UNAVAILABLE'].includes(msg.errorCode)) {
                setPendingSale(null);
                setResult(null);
              }
              setErrorMessage(msg.message || 'An error occurred while processing voice request.');
              setState('ERROR');
              break;

            case 'audio_out':
              if (msg.draftId && msg.draftId !== activeDraft.current) break;
              if (msg.data && expectAudio.current && !isMutedRef.current) {
                expectAudio.current = false;
                setState('SPEAKING');
                playBase64Audio(msg.data);
              } else if (isMutedRef.current) {
                setState(curr => curr === 'SPEAKING' ? 'READY' : curr);
              }
              break;
          }
        } catch (err) {
          console.warn('Could not parse voice message:', err);
        }
      };

      ws.onerror = () => {
        if (wsRef.current !== ws) return;
        isConnectingRef.current = false;
        // Do not throw an infinite loop, quietly mark as DISCONNECTED
        setState('DISCONNECTED');
      };

      ws.onclose = () => {
        if (wsRef.current !== ws) return;
        setReplyPreview('');
        disableLoop();
        releaseMic();
        if (saving.current) setErrorMessage('Connection lost while saving. Check Sales before retrying.');
        saving.current = false;
        setPendingSale(null);
        setResult(old => old?.kind === 'stock' || old?.kind === 'repayment' || old?.kind === 'payment' ? null : old);
        isConnectingRef.current = false;
        setHistorySocket(null);
        wsRef.current = null;
        setState('DISCONNECTED');
      };
    } catch (_) {
      isConnectingRef.current = false;
      setState('DISCONNECTED');
    }
  }, [disableLoop, playBase64Audio, releaseMic, rememberTemporary]);

  const stopListening = useCallback(() => {
    if (!processorRef.current) return;
    releaseMic();
    if (wsRef.current?.readyState !== WebSocket.OPEN) {
      setState('DISCONNECTED');
      return;
    }
    setState('PROCESSING');
    expectAudio.current = true;
    wsRef.current.send(JSON.stringify({ type: 'audio_end', turn: generation.current, language: recordingLanguage.current }));
  }, [releaseMic]);

  const listen = useCallback(async (language = 'en', resume = false) => {
    if (processorRef.current || saving.current) return;
    if (wsRef.current?.readyState !== WebSocket.OPEN) {
      setErrorMessage('Reconnect to use the microphone.');
      return;
    }
    interruptSpeaking();
    const turn = generation.current;
    if (!resume) {
      setState('LISTENING');
      enabled.current = handsFree;
      setContinuous(handsFree);
    }
    const clearPrevious = () => {
      setReviewSpeech("");
      setErrorMessage(null);
      setSaleSuccessMessage(null);
      setTranscript('');
      setReplyPreview('');
      setSpokenReply('');
      setResult(old => old?.kind === 'payment' ? old : null);
    };
    if (!resume) clearPrevious();
    recordingLanguage.current = language;
    try {
      const audioContext = audioContextRef.current ?? new AudioContext({ sampleRate: 16000 });
      audioContextRef.current = audioContext;
      await audioContext.resume();
      if (turn !== generation.current) return;
      const stream = await navigator.mediaDevices.getUserMedia({
        audio: {
          channelCount: 1,
          sampleRate: 16000,
          echoCancellation: true,
          noiseSuppression: true,
          autoGainControl: true,
        },
      });
      if (turn !== generation.current || wsRef.current?.readyState !== WebSocket.OPEN) {
        stream.getTracks().forEach(track => track.stop());
        return;
      }
      mediaStreamRef.current = stream;
      stream.getAudioTracks()[0]?.addEventListener('ended', () => {
        if (mediaStreamRef.current === stream) endSession();
      });
      // Keep a short local lead-in so idle time never opens a transcription request.
      const leadIn: string[] = [];
      let streaming = !handsFree;
      if (streaming) recordingTimer.current = window.setTimeout(stopListening, 25000);
      const source = audioContext.createMediaStreamSource(stream);
      const processor = audioContext.createScriptProcessor(1024, 1, 1);
      // Track speech in audio time so slow UI frames cannot truncate a word.
      let speechSeconds = 0;
      let silenceSeconds = 0;
      let noiseFloor = 0.003;
      processorRef.current = processor;

      processor.onaudioprocess = (e) => {
        if (processorRef.current !== processor || wsRef.current?.readyState !== WebSocket.OPEN) return;
        const inputData = e.inputBuffer.getChannelData(0);
        energy.current = Math.sqrt(inputData.reduce((sum,v)=>sum+v*v,0)/Math.max(1,inputData.length));
        const duration = inputData.length / audioContext.sampleRate;
        if (energy.current > Math.min(0.04, Math.max(0.008, noiseFloor * 3))) {
          speechSeconds += duration;
          silenceSeconds = 0;
        } else {
          noiseFloor = noiseFloor * 0.9 + energy.current * 0.1;
          silenceSeconds += duration;
          if (speechSeconds < (handsFree ? 0.2 : 0.55) && silenceSeconds > 0.35) speechSeconds = 0;
        }
        const pcm16 = new Int16Array(inputData.length);
        for (let i = 0; i < inputData.length; i++) {
          const s = Math.max(-1, Math.min(1, inputData[i]));
          pcm16[i] = s < 0 ? s * 0x8000 : s * 0x7fff;
        }

        const uint8 = new Uint8Array(pcm16.buffer);
        let binary = '';
        for (let i = 0; i < uint8.length; i++) {
          binary += String.fromCharCode(uint8[i]);
        }
        const base64Audio = btoa(binary);
        if (!streaming) {
          leadIn.push(base64Audio);
          if (leadIn.length > 12) leadIn.shift();
          if (speechSeconds < 0.2) return;
          streaming = true;
          clearPrevious();
          recordingTimer.current = window.setTimeout(stopListening, 24000);
          for (const data of leadIn) {
            wsRef.current.send(JSON.stringify({ type: 'audio', language, turn, data }));
          }
          leadIn.length = 0;
          return;
        }

        wsRef.current.send(
          JSON.stringify({
            type: 'audio',
            language,
            turn,
            data: base64Audio,
          })
        );
        if (speechSeconds >= (handsFree ? 0.2 : 0.55) && silenceSeconds >= (handsFree ? 1.1 : 1.45)) stopListening();
      };

      source.connect(processor);
      processor.connect(audioContext.destination);
      setState('LISTENING');
    } catch {
      if (turn !== generation.current) return;
      disableLoop();
      releaseMic();
      setErrorMessage('Microphone access required to speak with DukaanSaathi.');
      setState('READY');
    }
  }, [disableLoop, endSession, handsFree, interruptSpeaking, releaseMic, stopListening]);

  useEffect(() => {
    if (!continuous || (state !== 'READY' && state !== 'CONFIRMATION_REQUIRED')) return;
    // Draft audio is synthesized asynchronously and may never arrive.
    const delay = state === 'CONFIRMATION_REQUIRED' && expectAudio.current ? 8000 : 300;
    const timer = window.setTimeout(() => {
      if (enabled.current && !document.hidden && !saving.current && !audioQueueRef.current.length) {
        void listen(recordingLanguage.current, true);
      }
    }, delay);
    return () => window.clearTimeout(timer);
  }, [continuous, state, listen]);

  // Also invalidate the old connection: a timed-out server may still finish a request.
  // Never auto-replay a write. An interrupted confirmation has an unknown outcome.
  useEffect(() => {
    if (state !== 'PROCESSING') return;
    const socket = wsRef.current;
    const timer = window.setTimeout(() => {
      if (socket !== wsRef.current) return;
      generation.current++;
      disableLoop();
      releaseMic();
      expectAudio.current = false;
      pendingQuestion.current = '';
      activeDraft.current = null;
      setPendingSale(null);
      setResult(null);
      setReplyPreview('');
      setHistorySocket(null);
      setErrorMessage('The request timed out. Reconnect and check your records before retrying.');
      setState('ERROR');
      saving.current = false;
      if (socket) {
        wsRef.current = null;
        socket.close();
      }
    }, 22000);
    return () => window.clearTimeout(timer);
  }, [state, disableLoop, releaseMic]);

  const sendTextCommand = useCallback(
    async (text: string, language = 'en') => {
      if (!text.trim() || (state === 'LISTENING' && !enabled.current) || state === 'PROCESSING') return;
      releaseMic();
      interruptSpeaking();
      setErrorMessage(null);
      setSaleSuccessMessage(null);
      const turn = generation.current;
      setResult(null);
      setReplyPreview('');
      setSpokenReply('');
      setReviewSpeech("");
      pendingQuestion.current = text;
      setTranscript(text);
      setState('PROCESSING');

      // If WebSocket is open, send via WebSocket
      if (wsRef.current && wsRef.current.readyState === WebSocket.OPEN) {
        wsRef.current.send(
          JSON.stringify({
            type: 'text_query', turn,
            text,
            language,
          })
        );
        return;
      }

      // Robust fallback to HTTP /api/ai/query if WebSocket is unavailable
      try {
        const res = await aiApi.query(text, language);
        if (generation.current !== turn) return;
        if (res.queryType === 'CREATE_SALE' && res.data) {
          setPendingSale(null);
          setSaleSuccessMessage(null);
          setErrorMessage('A live connection is required to review this sale. Reconnect and repeat the command, or use manual billing.');
          setState('ERROR');
        } else {
          if (res.queryType === 'SHOP_ANSWER' && (res.data as { page?: string })?.page === 'inventory')
            setResult({kind:'navigate', page:'inventory'});
          if (res.turn) setTurns(old => [...old, res.turn!]);
          else rememberTemporary(text, res.reply, false);
          pendingQuestion.current = "";
          setSpokenReply(res.reply);
          setState('READY');
        }
      } catch (err: unknown) {
        if (generation.current !== turn) return;
        const error = err as { response?: { data?: { message?: string } } };
        setErrorMessage(error.response?.data?.message || 'Failed to process shop request.');
        setState('READY');
      }
    },
    [interruptSpeaking, pendingSale, state, releaseMic, rememberTemporary]
  );

  const editLine = useCallback((draftId:string,index:number,quantity:string) => {
    const socket = wsRef.current;
    if (socket?.readyState !== WebSocket.OPEN || saving.current) {
      setErrorMessage("Reconnect to revise the bill.");
      return;
    }
    interruptSpeaking();
    setState("PROCESSING");
    setSpokenReply("");
    setErrorMessage(null);
    socket.send(JSON.stringify({type:"edit_line", turn: generation.current,draftId,index,quantity}));
  },[interruptSpeaking]);

  const editPayment = useCallback((draftId: string, mode: string, value: string) => {
    const socket = wsRef.current;
    if (socket?.readyState !== WebSocket.OPEN || saving.current) return;
    interruptSpeaking();
    setSpokenReply('Review the updated payment before confirming.');
    const amount = /^\d+(\.\d{1,2})?$/.test(value) ? Number(value) : null;
    socket.send(JSON.stringify({type: 'edit_payment', turn: generation.current, draftId, mode, amount}));
  }, [interruptSpeaking]);

  const confirmSale = useCallback(
    (draftId: string, paymentMode?: string, amount?: number) => {
      if (saving.current) return;
      interruptSpeaking();
      setErrorMessage(null);
      if (wsRef.current && wsRef.current.readyState === WebSocket.OPEN) {
        activeDraft.current = null;
        saving.current = true;
        setState('PROCESSING');
        wsRef.current.send(
          JSON.stringify({
            type: 'confirm_sale', turn: generation.current,
            paymentMode,
            amount,
            draftId,
          })
        );
        return;
      }

      setSaleSuccessMessage(null);
      setErrorMessage('The connection closed before confirmation. Reconnect and review your sales before retrying.');
      setState('ERROR');
    },
    [interruptSpeaking]
  );

  const decideStock = useCallback((id: string, confirm: boolean) => {
    const socket = wsRef.current;
    if (saving.current || socket?.readyState !== WebSocket.OPEN) return;
    interruptSpeaking();
    saving.current = true;
    setState('PROCESSING');
    socket.send(JSON.stringify({type: 'stock_decision', turn: generation.current, id, confirm}));
  }, [interruptSpeaking]);

  const cancelSale = useCallback((draftId: string) => {
    activeDraft.current = null;
    interruptSpeaking();
    if (wsRef.current && wsRef.current.readyState === WebSocket.OPEN) {
      wsRef.current.send(
        JSON.stringify({
          type: 'cancel_sale', turn: generation.current,
          draftId,
        })
      );
    }
    setPendingSale(null);
    setState('READY');
  }, [interruptSpeaking]);

  // Connect ONLY ONCE on mount or when token actually changes
  useEffect(() => {
    pendingQuestion.current = "";
    setTurns([]);
    setHistoryUnavailable(false);
    if (token) {
      connect();
    }
    return () => {
      disconnect();
    };
  }, [token, connect, disconnect]);

  return {
    readHistory: historySocket ? readHistory : undefined,
    turns, historyUnavailable, result, decideStock, editPayment, editLine,
    energy,playbackLevel,
    state,
    transcript,
    spokenReply, replyPreview,
    pendingSale,
    saleSuccessMessage,
    errorMessage,
    isMuted,
    shopVocabulary,
    connect,
    disconnect,
    startListening: listen,
    reviewSpeech, continuous, endSession,
    stopListening,
    sendTextCommand,
    confirmSale,
    cancelSale,
    interruptSpeaking,
  };
}
