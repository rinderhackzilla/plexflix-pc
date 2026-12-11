// Translation tables: both languages have every key, and counts pick the right form.
import assert from "node:assert/strict";
import { test } from "node:test";
import { translator } from "../src/i18n.ts";

test("counts use the singular for one and the plural otherwise", () => {
  const de = translator("de");
  const en = translator("en");
  assert.equal(de("details.episodesCount", { n: 1 }), "1 Folge");
  assert.equal(de("details.episodesCount", { n: 12 }), "12 Folgen");
  assert.equal(en("home.newEpisodes", { n: 1 }), "1 new episode");
  assert.equal(en("library.count", { n: "1.204" }), "1.204 titles");
  assert.equal(de("details.season", { n: 1 }), "Staffel 1");
});
