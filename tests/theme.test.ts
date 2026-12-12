// The five Android theme presets: ids, legacy ids and the contrast rules of the Android design system.
import assert from "node:assert/strict";
import { test } from "node:test";
import { THEMES, themeFromId, themeSwatches, themeVariables } from "../src/theme.ts";
import { contrastRatio } from "../src/media.ts";

const rgb = (hex: string): [number, number, number] =>
  [1, 3, 5].map((i) => parseInt(hex.slice(i, i + 2), 16)) as [number, number, number];

test("the five presets use the Android ids, names and order", () => {
  assert.deepEqual(THEMES.map((theme) => theme.id), ["velvet_gallery", "midnight_sapphire", "royal_amethyst", "orchid_noir", "deep_petrol"]);
  assert.deepEqual(THEMES.map((theme) => theme.name), ["Default", "Sapphire Night", "Amethyst Dusk", "Orchid Noir", "Deep Petrol"]);
});

test("stored ids read like Android's AppThemePreset.fromId", () => {
  assert.equal(themeFromId("deep_petrol").id, "deep_petrol");
  assert.equal(themeFromId(" Orchid_Noir ").id, "orchid_noir");
  assert.equal(themeFromId("emerald_noir").id, "deep_petrol");
  assert.equal(themeFromId("something_else").id, "velvet_gallery");
  assert.equal(themeFromId(null).id, "velvet_gallery");
});

test("every preset keeps the Android contrast rules", () => {
  for (const { id, palette } of THEMES) {
    assert.ok(contrastRatio(rgb(palette.onAccent), rgb(palette.accent)) >= 7, `${id} onAccent on accent`);
    assert.ok(contrastRatio(rgb(palette.accent), rgb(palette.surfaceDark)) >= 3, `${id} accent on surfaceDark`);
    assert.equal(palette.amber, "#F59E0B", `${id} keeps the status amber`);
  }
});

test("swatches and CSS variables come from the palette", () => {
  const sapphire = themeFromId("midnight_sapphire");
  assert.deepEqual(themeSwatches(sapphire), ["#8FB4FF", "#18213A"]);
  const variables = themeVariables(sapphire);
  assert.equal(variables["--accent"], "#8FB4FF");
  assert.equal(variables["--on-accent"], "#0A1530");
  assert.equal(variables["--focus-ring"], "#8FB4FFF2");
  assert.equal(Object.keys(variables).length, 12);
});
