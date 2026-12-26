import { formatAbsoluteTimeVi, formatChatListTime, formatDayLabel } from "./dateUtils";

describe("dateUtils", () => {
  describe("formatAbsoluteTimeVi", () => {
    it("returns empty string for missing or invalid timestamps", () => {
      expect(formatAbsoluteTimeVi(null)).toBe("");
      expect(formatAbsoluteTimeVi(undefined)).toBe("");
      expect(formatAbsoluteTimeVi("")).toBe("");
      expect(formatAbsoluteTimeVi("not-a-date")).toBe("");
    });

    it("formats a valid timestamp with en-GB short date and time", () => {
      const formatted = formatAbsoluteTimeVi("2026-04-29T14:30:00.000Z");

      // Locale output can vary slightly by environment (comma/space), but date and time parts stay stable.
      expect(formatted).toMatch(/29\/04\/2026/);
      expect(formatted).toMatch(/\d{1,2}:\d{2}/);
    });
  });

  describe("formatChatListTime", () => {
    // Dates without a zone are local, like the days the user sees.
    beforeEach(() => {
      vi.useFakeTimers();
      vi.setSystemTime(new Date("2026-07-30T12:00:00"));
    });

    afterEach(() => {
      vi.useRealTimers();
    });

    it.each([
      ["2026-07-30T00:05:00", "00:05"],
      ["2026-07-29T23:59:00", "Wed"],
      ["2026-07-24T08:00:00", "Fri"],
      ["2026-07-23T08:00:00", "23/07/2026"],
      [null, ""],
      ["not-a-date", ""],
    ])("formats %s as %j", (timestamp, expected) => {
      expect(formatChatListTime(timestamp)).toBe(expected);
    });
  });

  describe("formatDayLabel", () => {
    beforeEach(() => {
      vi.useFakeTimers();
      vi.setSystemTime(new Date("2026-07-30T00:10:00"));
    });

    afterEach(() => {
      vi.useRealTimers();
    });

    it.each([
      ["2026-07-30T00:05:00", /^Today$/],
      ["2026-07-29T23:59:00", /^Yesterday$/],
      ["2026-07-20T12:00:00", /^Mon,? 20 July$/],
      ["2025-07-20T12:00:00", /^Sun,? 20 July 2025$/],
      ["not-a-date", /^$/],
    ])("formats %s", (timestamp, expected) => {
      expect(formatDayLabel(timestamp)).toMatch(expected);
    });
  });
});
