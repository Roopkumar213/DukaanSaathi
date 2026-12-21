import { useState } from 'react';
import { Rotate3d } from 'lucide-react';
export default function Turntable() {
  const [front, turn] = useState(false);
  const [ready, load] = useState(false);
  const [error, fail] = useState(false);
  async function rotate() {
    if (!ready) {
      const sprite = new Image();
      sprite.src = '/turn.webp';
      try {
        await sprite.decode();
      } catch {
        fail(true);
        return;
      }
      load(true);
    }
    turn(!front);
  }
  return (
    <button
      className="turntable"
      data-ready={ready}
      aria-label="Front view of shop"
      aria-pressed={front}
      onClick={rotate}
    >
      <img
        width="1200"
        height="1040"
        fetchPriority="high"
        srcSet="/shop-small.webp 600w, /kirana.webp 1200w"
        sizes="(max-width:767px) 78vw, 560px"
        src="/kirana.webp"
        alt="Miniature DukaanSaathi grocery store"
      />
      <Rotate3d className="turn-icon" size={36} />
      {error && <span role="alert">Rotation unavailable</span>}
    </button>
  );
}
