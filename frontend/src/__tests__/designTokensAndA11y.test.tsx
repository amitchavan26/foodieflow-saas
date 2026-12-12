import fs from "node:fs";
import path from "node:path";
import { describe, expect, it } from "vitest";

const APP_DIR = path.resolve(__dirname, "../app");
const GLOBALS_CSS = fs.readFileSync(path.join(APP_DIR, "globals.css"), "utf8");

function parseHexVars(block: string): Record<string, string> {
  const vars: Record<string, string> = {};
  for (const match of block.matchAll(/(--[a-z0-9-]+)\s*:\s*(#[0-9a-fA-F]{6})\b/g)) {
    vars[match[1]] = match[2].toLowerCase();
  }
  return vars;
}

function relativeLuminance(hex: string): number {
  const channels = [1, 3, 5]
    .map((idx) => parseInt(hex.slice(idx, idx + 2), 16) / 255)
    .map((v) => (v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4)));
  return 0.2126 * channels[0] + 0.7152 * channels[1] + 0.0722 * channels[2];
}

function contrastRatio(hexA: string, hexB: string): number {
  const lumA = relativeLuminance(hexA);
  const lumB = relativeLuminance(hexB);
  const lighter = Math.max(lumA, lumB);
  const darker = Math.min(lumA, lumB);
  return (lighter + 0.05) / (darker + 0.05);
}

describe("Design tokens contrast, reduced-motion, and route boundaries", () => {
  const darkMarker = "@media (prefers-color-scheme: dark)";
  const darkIdx = GLOBALS_CSS.indexOf(darkMarker);
  const lightVars = parseHexVars(darkIdx >= 0 ? GLOBALS_CSS.slice(0, darkIdx) : GLOBALS_CSS);
  const darkVars = {
    ...lightVars,
    ...parseHexVars(darkIdx >= 0 ? GLOBALS_CSS.slice(darkIdx) : ""),
  };

  const textPairs: [string, string][] = [
    ["--foreground", "--background"],
    ["--foreground", "--surface"],
    ["--foreground", "--surface-muted"],
    ["--muted", "--background"],
    ["--muted", "--surface"],
    ["--muted", "--surface-muted"],
    ["--accent-foreground", "--accent"],
    ["--accent-foreground", "--accent-hover"],
    ["--accent-soft-text", "--accent-soft"],
    ["--accent-soft-text", "--surface"],
    ["--accent-soft-text", "--background"],
    ["--danger-foreground", "--danger"],
    ["--danger-foreground", "--danger-hover"],
    ["--danger-soft-text", "--danger-soft"],
    ["--danger-soft-text", "--surface"],
    ["--success-soft-text", "--success-soft"],
    ["--warning-soft-text", "--warning-soft"],
    ["--info-soft-text", "--info-soft"],
  ];

  const uiPairs: [string, string][] = [
    ["--focus-ring", "--background"],
    ["--focus-ring", "--surface"],
    ["--focus-ring", "--surface-muted"],
    ["--border", "--background"],
    ["--border", "--surface"],
    ["--border", "--surface-muted"],
    ["--accent", "--surface"],
    ["--accent", "--surface-muted"],
    ["--danger", "--surface"],
    ["--danger", "--surface-muted"],
  ];

  it("enforces WCAG AA (>= 4.5:1) for all light and dark text/background token pairs", () => {
    for (const [theme, vars] of [
      ["light", lightVars],
      ["dark", darkVars],
    ] as const) {
      for (const [fg, bg] of textPairs) {
        expect(vars[fg], `${theme} missing ${fg}`).toBeDefined();
        expect(vars[bg], `${theme} missing ${bg}`).toBeDefined();
        const ratio = contrastRatio(vars[fg], vars[bg]);
        expect(
          ratio,
          `${theme} ${fg}(${vars[fg]}) on ${bg}(${vars[bg]}) contrast ${ratio.toFixed(2)} < 4.5`,
        ).toBeGreaterThanOrEqual(4.5);
      }
    }
  });

  it("enforces WCAG 1.4.11 (>= 3.0:1) for focus rings and UI borders in light and dark themes", () => {
    for (const [theme, vars] of [
      ["light", lightVars],
      ["dark", darkVars],
    ] as const) {
      for (const [fg, bg] of uiPairs) {
        expect(vars[fg], `${theme} missing ${fg}`).toBeDefined();
        expect(vars[bg], `${theme} missing ${bg}`).toBeDefined();
        const ratio = contrastRatio(vars[fg], vars[bg]);
        expect(
          ratio,
          `${theme} ${fg}(${vars[fg]}) on ${bg}(${vars[bg]}) contrast ${ratio.toFixed(2)} < 3.0`,
        ).toBeGreaterThanOrEqual(3.0);
      }
    }
  });

  it("handles prefers-reduced-motion: reduce globally", () => {
    expect(GLOBALS_CSS).toContain("@media (prefers-reduced-motion: reduce)");
    expect(GLOBALS_CSS).toContain("animation-duration: 0.01ms !important");
    expect(GLOBALS_CSS).toContain("transition-duration: 0.01ms !important");
    expect(GLOBALS_CSS).toContain("scroll-behavior: auto !important");
  });

  it("has app-wide not-found.tsx and per-route loading.tsx/error.tsx boundaries", () => {
    expect(fs.existsSync(path.join(APP_DIR, "not-found.tsx"))).toBe(true);
    const routeDirs = [
      "",
      "login",
      "register",
      "notifications",
      "orders/[id]/track",
      "profile/orders",
      "restaurants/[id]",
      "owner",
      "owner/orders",
      "driver",
      "partner/driver",
      "partner/restaurant",
      "admin",
    ];
    for (const rel of routeDirs) {
      const dir = path.join(APP_DIR, rel);
      expect(fs.existsSync(path.join(dir, "loading.tsx")), `${rel || "/"} loading.tsx`).toBe(true);
      expect(fs.existsSync(path.join(dir, "error.tsx")), `${rel || "/"} error.tsx`).toBe(true);
    }
  });
});
