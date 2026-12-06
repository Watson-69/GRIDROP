import { useCallback, useEffect, useRef, useState } from 'react';

export function useCopyFeedback(resetDelayMs = 1800) {
  const [copiedKey, setCopiedKey] = useState<string | null>(null);
  const timerRef = useRef<number | null>(null);

  useEffect(() => {
    return () => {
      if (timerRef.current !== null) {
        window.clearTimeout(timerRef.current);
      }
    };
  }, []);

  const copy = useCallback(
    async (key: string, text: string) => {
      if (!navigator.clipboard) return;
      try {
        await navigator.clipboard.writeText(text);
        setCopiedKey(key);
        if (timerRef.current !== null) {
          window.clearTimeout(timerRef.current);
        }
        timerRef.current = window.setTimeout(() => {
          setCopiedKey((curr) => (curr === key ? null : curr));
        }, resetDelayMs);
      } catch {
        // Clipboard blocked; text remains selectable
      }
    },
    [resetDelayMs]
  );

  return { copiedKey, copy };
}
