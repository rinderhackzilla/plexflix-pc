import { type ReactNode, useEffect, useState } from "react";
import { useI18n } from "./i18n";
import wordmark from "./assets/brand/plexflix-wordmark.png";
import mark from "./assets/brand/plexflix-mark.png";

/** The Plexflix wordmark (Android `logo_plexflix_wordmark.png`, 640 × 159). */
export function Wordmark({ className = "", label = true }: { className?: string; label?: boolean }) {
  return <img className={`wordmark-logo ${className}`} src={wordmark} width={640} height={159}
    alt={label ? "Plexflix" : ""} aria-hidden={label ? undefined : true} draggable={false} />;
}

/** The Plexflix mark (Android `PlexflixMark`, `logo_plexflix_mark.png`, 139 × 256). */
export function Mark({ className = "" }: { className?: string }) {
  return <img className={`mark-logo ${className}`} src={mark} width={139} height={256} alt="" aria-hidden="true" draggable={false} />;
}

/** After this long the loading screen offers a restart (Android `PlexflixLoadingBackground.SLOW_AFTER_MS`). */
export const SLOW_AFTER_MS = 25_000;

/**
 * The one loading screen from start until the shell (Android `PlexflixLoadingScreen`): diagonal gradient,
 * the wordmark, a spinner and a line below. A load that never finishes turns into a restart offer, which
 * on Windows reloads the window; the sign-in stays stored.
 */
export function LoadingScreen({ text, children }: { text: string; children?: ReactNode }) {
  const { t } = useI18n();
  const [slow, setSlow] = useState(false);
  useEffect(() => {
    const timer = window.setTimeout(() => setSlow(true), SLOW_AFTER_MS);
    return () => window.clearTimeout(timer);
  }, []);
  return <main className={`loading-screen${slow ? " slow" : ""}`} data-screen="opening">
    <Wordmark className="loading-logo" />
    <div className="loading-below">
      <span className="loading-spinner" aria-hidden="true" />
      {slow ? <>
        <p role="alert" className="loading-slow">{t("app.slow")}</p>
        <button className="primary" autoFocus onClick={() => window.location.reload()}>{t("app.restart")}</button>
      </> : <p role="status" className="loading-text">{text}</p>}
      {children}
    </div>
  </main>;
}
