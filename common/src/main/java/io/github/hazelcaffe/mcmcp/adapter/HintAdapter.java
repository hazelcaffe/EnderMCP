package io.github.hazelcaffe.mcmcp.adapter;

import io.github.hazelcaffe.mcmcp.api.AdapterRegistrar;
import io.github.hazelcaffe.mcmcp.api.McMcpAdapter;

/** For mods that need no tools of their own, only a word on how they change what the others do. */
record HintAdapter(String modId, String hint) implements McMcpAdapter {
    @Override public void register(AdapterRegistrar registrar) { registrar.hint(hint); }
}
