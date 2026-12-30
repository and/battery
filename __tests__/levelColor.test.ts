import { timeLeft } from '../src/screens/HomeScreen';
import { levelColor } from '../src/utils/levelColor';

test('the number reddens from 15 points above the threshold down to 5%', () => {
  const at = (level: number) => levelColor(level, 20, '#ffffff', '#ff0000');
  expect(at(100)).toBe('#ffffff');
  expect(at(35)).toBe('#ffffff');
  expect(at(20)).toBe('#ff8080');
  expect(at(5)).toBe('#ff0000');
  expect(at(1)).toBe('#ff0000');
});

test('time left reads in hours and whole minutes, rounded up', () => {
  expect(
    [7_500_000, 7_200_000, 872_000, 60_000, 7_200, 0].map(ms => timeLeft(ms)),
  ).toEqual(['2 hr 5 min', '2 hr', '15 min', '1 min', '1 min', '1 min']);
});
