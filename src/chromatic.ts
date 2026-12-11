import { useEffect } from "react";
import { ambientColor } from "./media";

const DEFAULT = "52, 18, 32";
let current: string | null = null;

/**
 * Chromatic Environment: tints the app background with the color of the
 * artwork in view. The artwork is read through the art protocol at a tiny
 * size; a picture that cannot be read leaves the Plexflix default color.
 */
export function useAmbient(source: string | undefined) {
  useEffect(() => {
    if (!source) return;
    let active = true;
    const image = new Image();
    image.crossOrigin = "anonymous";
    image.decoding = "async";
    image.onload = () => {
      if (!active) return;
      try {
        const canvas = document.createElement("canvas");
        canvas.width = 24;
        canvas.height = 14;
        const context = canvas.getContext("2d", { willReadFrequently: true });
        if (!context) return;
        context.drawImage(image, 0, 0, canvas.width, canvas.height);
        const color = ambientColor(context.getImageData(0, 0, canvas.width, canvas.height).data);
        if (color) setAmbient(color.join(", "));
      } catch {
        // A tainted canvas or decode error keeps the current color.
      }
    };
    image.src = source;
    return () => { active = false; };
  }, [source]);
}

export function setAmbient(rgb: string | null) {
  const value = rgb ?? DEFAULT;
  if (value === current) return;
  current = value;
  document.documentElement.style.setProperty("--ambient", value);
}
