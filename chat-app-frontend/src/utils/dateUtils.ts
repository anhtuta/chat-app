/**
 * Formats a timestamp as an absolute local date/time string, e.g. "29/04/2026, 14:30".
 * Uses the en-GB locale for a stable day/month order.
 */
export function formatAbsoluteTimeVi(timestamp?: string | number | Date | null): string {
  if (!timestamp) {
    return "";
  }

  const date = new Date(timestamp);

  if (Number.isNaN(date.getTime())) {
    return "";
  }

  // E.g. "29/04/2026, 14:30"
  return new Intl.DateTimeFormat("en-GB", {
    dateStyle: "short",
    timeStyle: "short",
  }).format(date);
}

const DAY_IN_MILLIS = 24 * 60 * 60 * 1000;

/** Local midnight of the timestamp's day, so that two timestamps can be compared by day. */
function startOfLocalDay(date: Date): number {
  return new Date(date.getFullYear(), date.getMonth(), date.getDate()).getTime();
}

/** Days between the timestamp's local day and today. Rounded, because a day with a clock change is not 24 hours. */
function getDaysAgo(date: Date): number {
  return Math.round((startOfLocalDay(new Date()) - startOfLocalDay(date)) / DAY_IN_MILLIS);
}

/** Formats a timestamp as a local time of day, e.g. "14:30". */
export function formatTimeOfDay(timestamp?: string | number | Date | null): string {
  const date = new Date(timestamp ?? NaN);
  if (Number.isNaN(date.getTime())) {
    return "";
  }
  return new Intl.DateTimeFormat("en-GB", { hour: "2-digit", minute: "2-digit" }).format(date);
}

/** Formats a chat's latest message time: "14:30" today, "Mon" within the last week, then "29/04/2026". */
export function formatChatListTime(timestamp?: string | number | Date | null): string {
  const date = new Date(timestamp ?? NaN);
  if (Number.isNaN(date.getTime())) {
    return "";
  }

  const daysAgo = getDaysAgo(date);
  if (daysAgo <= 0) {
    return formatTimeOfDay(date);
  }
  if (daysAgo < 7) {
    return new Intl.DateTimeFormat("en-GB", { weekday: "short" }).format(date);
  }
  return new Intl.DateTimeFormat("en-GB", { dateStyle: "short" }).format(date);
}

/** Formats a timestamp's day for a divider: "Today", "Yesterday", "Mon, 21 December", with the year if it isn't this one. */
export function formatDayLabel(timestamp?: string | number | Date | null): string {
  const date = new Date(timestamp ?? NaN);
  if (Number.isNaN(date.getTime())) {
    return "";
  }

  const daysAgo = getDaysAgo(date);
  if (daysAgo === 0) {
    return "Today";
  }
  if (daysAgo === 1) {
    return "Yesterday";
  }
  return new Intl.DateTimeFormat("en-GB", {
    weekday: "short",
    day: "numeric",
    month: "long",
    year: date.getFullYear() === new Date().getFullYear() ? undefined : "numeric",
  }).format(date);
}
