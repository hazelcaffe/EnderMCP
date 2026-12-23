package io.github.hazelcaffe.endermcp.mcp;

import com.google.gson.JsonObject;

/** A JSON-RPC protocol error, with the HTTP status it should be sent with. */
public final class RpcException extends Exception {
    public static final int PARSE_ERROR = -32700;
    public static final int INVALID_REQUEST = -32600;
    public static final int METHOD_NOT_FOUND = -32601;
    public static final int INVALID_PARAMS = -32602;
    public static final int INTERNAL_ERROR = -32603;
    /** Defined by MCP 2026-07-28. */
    public static final int HEADER_MISMATCH = -32020;
    /** Defined by MCP 2026-07-28. */
    public static final int UNSUPPORTED_PROTOCOL_VERSION = -32022;

    public final int code;
    public final int httpStatus;
    public final transient JsonObject data;

    public RpcException(int code, int httpStatus, String message) {
        this(code, httpStatus, message, null);
    }

    public RpcException(int code, int httpStatus, String message, JsonObject data) {
        super(message, null, false, false);
        this.code = code;
        this.httpStatus = httpStatus;
        this.data = data;
    }
}
