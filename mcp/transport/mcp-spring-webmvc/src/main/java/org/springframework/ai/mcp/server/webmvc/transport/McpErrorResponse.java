/*
 * Copyright 2023-present the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *      https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package org.springframework.ai.mcp.server.webmvc.transport;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.modelcontextprotocol.spec.McpSchema;
import org.jspecify.annotations.Nullable;

/**
 * JSON-RPC error response for messages that do not have a request identifier.
 *
 * @author Omer Ozkan
 * @since 2.0.1
 */
public record McpErrorResponse(@JsonProperty("jsonrpc") String jsonrpc, @JsonProperty("id") @Nullable Object id,
		@JsonProperty("error") McpErrorBody error) {

	McpErrorResponse(Object id, int code, String message) {
		this("2.0", id, new McpErrorBody(code, message, null));
	}

	McpErrorResponse(int code, String message) {
		this("2.0", null, new McpErrorBody(code, message, null));
	}

	McpErrorResponse(McpSchema.JSONRPCResponse.JSONRPCError error) {
		this("2.0", null, new McpErrorBody(error.code(), error.message(), error.data()));
	}

	/**
	 * JSON-RPC error details.
	 *
	 * @since 2.0.1
	 */
	public record McpErrorBody(int code, String message, @Nullable Object data) {
	}
}
