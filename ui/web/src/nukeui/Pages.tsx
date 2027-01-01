import { type ReactNode, useState } from "react";
import { useLayer } from "./layers";

export type Open = (page: string) => void;

/**
 * The home page, and one page at a time in its place. There is no way between them: the next one is there at once and
 * jiggles as it lands (nk-jiggle), also on the way back. The home page stays as it was left.
 */
export function Pages({ home, children }: { home(open: Open): ReactNode; children(page: string, close: () => void): ReactNode }) {
  const [page, setPage] = useState<string | null>(null);
  const [returned, setReturned] = useState(false);
  const close = () => {
    setPage(null);
    setReturned(true);
  };
  useLayer(close, page !== null);
  return (
    <div className="nk-host">
      <div className="nk-host" data-lands={(page === null && returned) || undefined} style={{ visibility: page !== null ? "hidden" : undefined }}>
        {home(setPage)}
      </div>
      {page !== null && <div className="nk-host" data-lands>{children(page, close)}</div>}
    </div>
  );
}
