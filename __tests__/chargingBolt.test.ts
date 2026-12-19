import {boltLayout} from '../src/screens/ChargingBolt';

test.each([240, 450, 800])(
  'centers the bolt in a %i dp battery independently of alarm settings',
  height => {
    const {size, bottom} = boltLayout(height);
    expect(size).toBeGreaterThan(0);
    expect(bottom).toBeGreaterThan(0);
    expect(bottom + size / 2).toBeCloseTo(height / 2);
  },
);
