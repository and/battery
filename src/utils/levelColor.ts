/**
 * Colour of the big battery number. It keeps its normal colour until the level
 * comes within 15 points of the low battery threshold, then shades evenly
 * towards red, and is fully red at 5% and below.
 */
export function levelColor(
  level: number,
  threshold: number,
  normal: string,
  red: string,
): string {
  const start = threshold + 15;
  const amount = Math.min(1, Math.max(0, (start - level) / (start - 5)));
  const channel = (hex: string, i: number) =>
    parseInt(hex.slice(1 + i * 2, 3 + i * 2), 16);
  return (
    '#' +
    [0, 1, 2]
      .map(i =>
        Math.round(
          channel(normal, i) + (channel(red, i) - channel(normal, i)) * amount,
        )
          .toString(16)
          .padStart(2, '0'),
      )
      .join('')
  );
}
