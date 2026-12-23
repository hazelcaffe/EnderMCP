package io.github.hazelcaffe.endermcp.adapter;

import io.github.hazelcaffe.endermcp.api.AdapterRegistrar;
import io.github.hazelcaffe.endermcp.api.EnderMcpAdapter;

/** For mods that need no tools of their own, only a word on how they change what the others do. */
record HintAdapter(String modId, String hint) implements EnderMcpAdapter {
    @Override public void register(AdapterRegistrar registrar) { registrar.hint(hint); }
}
