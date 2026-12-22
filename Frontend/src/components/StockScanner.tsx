import { useEffect, useRef, useState } from "react";
import { Button, Input, Modal } from "./ui";
import { useApp } from "../store";
type Detector = new () => {
  detect: (video: HTMLVideoElement) => Promise<{ rawValue: string }[]>;
};
export function StockScanner({ close }: { close: () => void }) {
  const { products, navigate } = useApp(),
    video = useRef<HTMLVideoElement>(null);
  const [message, setMessage] = useState(
      "Scan a shop label containing the product ID or name.",
    ),
    [entry, setEntry] = useState(""),
    [camera, setCamera] = useState(false);
  function lookup(code: string) {
    const item = products.find(
      (p) =>
        p.id === code.trim() ||
        p.name.toLowerCase() === code.trim().toLowerCase(),
    );
    if (item) {
      close();
      navigate("product-detail", { selectedProductId: item.id });
      return true;
    }
    setMessage(
      "No matching product in this shop. Check the label or enter the product name.",
    );
    return false;
  }
  const lookupRef = useRef(lookup);
  lookupRef.current = lookup;
  useEffect(() => {
    if (!camera) return;
    let stopped = false,
      stream: MediaStream | undefined,
      timer = 0;
    async function start() {
      try {
        const Native = (window as unknown as { BarcodeDetector?: Detector })
          .BarcodeDetector;
        if (!Native)
          throw Error(
            "Camera scanning is unavailable in this browser. Enter the label below or use a handheld scanner.",
          );
        const reader = new Native();
        stream = await navigator.mediaDevices.getUserMedia({
          video: { facingMode: { ideal: "environment" } },
        });
        if (stopped) {
          stream.getTracks().forEach((t) => t.stop());
          return;
        }
        const element = video.current!;
        element.srcObject = stream;
        await element.play();
        async function read() {
          if (stopped) return;
          try {
            const result = await reader.detect(element);
            if (!stopped && result[0]) {
              setEntry(result[0].rawValue);
              lookupRef.current(result[0].rawValue);
              setCamera(false);
              return;
            }
          } catch {
            /* Wait for the next camera frame. */
          }
          if (!stopped) timer = window.setTimeout(read, 300);
        }
        void read();
      } catch (e) {
        if (!stopped) {
          setMessage(e instanceof Error ? e.message : "Unable to start camera");
          setCamera(false);
        }
      }
    }
    void start();
    return () => {
      stopped = true;
      clearTimeout(timer);
      stream?.getTracks().forEach((t) => t.stop());
    };
  }, [camera]);
  return (
    <Modal open title="Scan stock label" onClose={close}>
      <div className="scanner">
        <p role="status">{message}</p>
        {camera ? (
          <video ref={video} playsInline muted />
        ) : (
          <Button variant="secondary" onClick={() => setCamera(true)}>
            Use camera
          </Button>
        )}
        <form
          onSubmit={(e) => {
            e.preventDefault();
            lookup(entry);
          }}
        >
          <Input
            label="Product ID or name"
            value={entry}
            onChange={(e) => setEntry(e.target.value)}
          />
          <Button type="submit" disabled={!entry.trim()}>
            Find product
          </Button>
        </form>
      </div>
    </Modal>
  );
}
