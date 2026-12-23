// A minimal writer for the few NBT types a level.dat needs.
import { gzipSync } from 'node:zlib';

export const byte = v => ({ t: 1, v }), int = v => ({ t: 3, v }), long = v => ({ t: 4, v: BigInt(v) }),
  float = v => ({ t: 5, v }), double = v => ({ t: 6, v }), str = v => ({ t: 8, v }),
  short = v => ({ t: 2, v }), bytes = v => ({ t: 7, v }), longs = v => ({ t: 12, v }),
  list = (type, v) => ({ t: 9, type, v }), compound = v => ({ t: 10, v });

const text = s => { const b = Buffer.from(s, 'utf8'); const l = Buffer.alloc(2); l.writeUInt16BE(b.length); return Buffer.concat([l, b]); };

function payload({ t, v, type }) {
  const b = Buffer.alloc(8);
  switch (t) {
    case 1: b.writeInt8(v); return b.subarray(0, 1);
    case 2: b.writeInt16BE(v); return b.subarray(0, 2);
    case 7: b.writeInt32BE(v.length); return Buffer.concat([b.subarray(0, 4), Buffer.from(v)]);
    case 12: { b.writeInt32BE(v.length); const d = Buffer.alloc(8 * v.length); v.forEach((x, i) => d.writeBigInt64BE(BigInt.asIntN(64, BigInt(x)), 8 * i)); return Buffer.concat([b.subarray(0, 4), d]); }
    case 3: b.writeInt32BE(v); return b.subarray(0, 4);
    case 4: b.writeBigInt64BE(v); return b;
    case 5: b.writeFloatBE(v); return b.subarray(0, 4);
    case 6: b.writeDoubleBE(v); return b;
    case 8: return text(v);
    case 9: b.writeInt8(type); b.writeInt32BE(v.length, 1); return Buffer.concat([b.subarray(0, 5), ...v.map(payload)]);
    case 10: return Buffer.concat([...Object.entries(v).flatMap(([k, x]) => [Buffer.from([x.t]), text(k), payload(x)]), Buffer.from([0])]);
    default: throw new Error('type ' + t);
  }
}

export const writeNbt = (root, name = '') => gzipSync(Buffer.concat([Buffer.from([10]), text(name), payload(root)]));
