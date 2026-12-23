import { readFileSync } from 'node:fs';
import { MC } from './versions.mjs';

// Mods for the in-game tests, downloaded into .mc-test and never part of this repository.
export const MODS = {
  'techreborn-fabric': { file: 'TechReborn-5.11.19.jar', url: 'https://cdn.modrinth.com/data/3eMENr4V/versions/CNwZZ4FD/TechReborn-5.11.19.jar', sha512: '7afde34c9769c7ccb053e8666833ead92cee615655fa187f5301eceac8b56f4d8602340afd2983c2f403ff6b1105f5bc639163b134e11eb64e25c331a224c7cd' },
  'reborncore-fabric': { file: 'RebornCore-5.11.19.jar', url: 'https://cdn.modrinth.com/data/3NCrJdj3/versions/QtkC5plA/RebornCore-5.11.19.jar', sha512: 'c2495cff8f8f0cb3d9e1841d116f1b3171db5b92223947c7b30c43ba4fa95617b935ea7fe6c97c9a9e1df9ef122d7c3c89d524d445ce086d92fe70680a0dcacb' },
  'mekanism-neoforge': { file: 'Mekanism-1.21.1-10.7.20.86.jar', url: 'https://cdn.modrinth.com/data/Ce6I4WUE/versions/FySlQ9qE/Mekanism-1.21.1-10.7.20.86.jar', sha512: '713b88099d6bf6cf2c0c6d49a13583b0cb4519b43ccb2d7df448e14029ea3e1e06731402e3e3cc7b383c8566fbee8b4bfaae2b8cb0c59c458f414f191a8cb143' },
  'storagedrawers-fabric': { file: 'StorageDrawers-fabric-1.21.1-13.11.4.jar', url: 'https://cdn.modrinth.com/data/guitPqEi/versions/78LmfH8Z/StorageDrawers-fabric-1.21.1-13.11.4.jar', sha512: '1ec2f81b50708b610d0e7024d067ac630c0f9497307e68e1dc22ee41c6d196f2db3249cad6ab243f3192e73b6a569fb2936a96b9bf61a94ea67a643a5f5b6283' },
  'storagedrawers-forge': { file: 'StorageDrawers-forge-1.21.1-13.11.4.jar', url: 'https://cdn.modrinth.com/data/guitPqEi/versions/JLuKddPn/StorageDrawers-forge-1.21.1-13.11.4.jar', sha512: '7cdf7fc29cf7f1a3449f33d2635176f4bdc7fb6e18f480ad8c35d24b4f1fcf31f1f987d3fbc0d2f85f1d7fae52a71faae735fadee95cad2280f4475445dc6f17' },
  'jei-fabric': { file: 'jei-1.21.1-fabric-19.76.1.484.jar', url: 'https://cdn.modrinth.com/data/u6dRKJwZ/versions/VCxABAyw/jei-1.21.1-fabric-19.76.1.484.jar', sha512: '8751468c71ff32b9e6f34a9826cefb971ba84981965e76e6cec10fa65aaa22fb2daaded42aa3a8983077917c1e3dd716b180be47ea8b7a4f0b70bc2a2a98edb2' },
  'jei-neoforge': { file: 'jei-1.21.1-neoforge-19.76.1.484.jar', url: 'https://cdn.modrinth.com/data/u6dRKJwZ/versions/Eynzc0hl/jei-1.21.1-neoforge-19.76.1.484.jar', sha512: 'ba1534370217b888f4cec4381139029745ff99339fe8b0a787c10d9aa1544d178fa621766a26b01a4ea6503a249e1a3ae20275de5787aa107dff4ac007d9a9e8' },
  'jei-forge': { file: 'jei-1.21.1-forge-19.76.1.484.jar', url: 'https://cdn.modrinth.com/data/u6dRKJwZ/versions/K0i4bPez/jei-1.21.1-forge-19.76.1.484.jar', sha512: '328f138ccf32f9a663802aa22dd1d169985e3516eb33072b67f365426bddb12e19a66fdd268cf950fd8c6f772d69d43d7100f9cce8daf4737392a7c29572a643' },
  'config-fabric': { file: 'mezz_config-1.21.1-fabric-0.7.6.jar', url: 'https://cdn.modrinth.com/data/7tEfOcA7/versions/PX8ilsBA/mezz_config-1.21.1-fabric-0.7.6.jar', sha512: '282826b74c87e2e6d5d15ae56de8d38f10474f16d42c20e437ccbcc1690fd5394fc655e6fad7c9c813089661a40e3417290bae192e22cfea4d6c0de6326cf7cf' },
  'config-neoforge': { file: 'mezz_config-1.21.1-neoforge-0.7.6-standalone.jar', url: 'https://cdn.modrinth.com/data/7tEfOcA7/versions/SRjy4ICI/mezz_config-1.21.1-neoforge-0.7.6-standalone.jar', sha512: '66c19ab4325f1e1291ec9e1c8b3c8b66c6f8deac45084eba4d2b8a4b9d1e22e4365da68963e489cf66a6fc9a8c8858b2eb09ef0ab8c18bd9ccd5d507dbd10396' },
  'config-forge': { file: 'mezz_config-1.21.1-forge-0.7.6.jar', url: 'https://cdn.modrinth.com/data/7tEfOcA7/versions/tA95CO6H/mezz_config-1.21.1-forge-0.7.6.jar', sha512: 'f53dc0e80aa9280d69f776b08ec7936929a69e47c0ce58d0d7da9cecef2e21b1b4ca31f820fcb6089097b17ea41d184dfa6ea50b59f5051989616637159cb1f4' },
};

const LOCK = JSON.parse(readFileSync(new URL('../mods.lock.json', import.meta.url), 'utf8'));

/** Mods from mods.lock.json by slug, with everything they require. Quilt takes Fabric's. */
export function locked(loader, ...slugs) {
  const on = `@${MC}-${loader === 'quilt' ? 'fabric' : loader}`, all = new Map();
  const add = key => {
    if (all.has(key)) return;
    const m = LOCK[key];
    if (!m) throw new Error(`${key} is not in mods.lock.json. Run resolve-mods.mjs`);
    all.set(key, m);
    m.deps.forEach(add);
  };
  slugs.forEach(x => add(x + on));
  // The launcher adds Fabric API by itself.
  return [...all].filter(([k]) => !k.startsWith('fabric-api@')).map(([, m]) => m);
}
