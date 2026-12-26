import React, { useEffect, useState } from "react";

const SHOW_DELAY_MS = 1000;

/** Rendered while the connection is down. Waits a moment so that the first connect doesn't flash it. */
function ReconnectBanner() {
  const [isVisible, setIsVisible] = useState(false);

  useEffect(() => {
    const timeoutId = window.setTimeout(() => setIsVisible(true), SHOW_DELAY_MS);
    return () => window.clearTimeout(timeoutId);
  }, []);

  return (
    <div className="reconnect-banner-wrapper" role="status">
      {isVisible ? (
        <p>Connection lost. Reconnecting…</p>
      ) : null}
    </div>
  );
}

export default ReconnectBanner;
