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

import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.spec.McpSchema;

/**
 * Strategy for mapping failures during MCP message handling to JSON-RPC errors.
 * Implementations must return a non-null error that is safe to expose to clients.
 *
 * @author Omer Ozkan
 * @since 2.0.1
 */
public interface McpErrorHandler {

	/**
	 * Handles a failure while processing a JSON-RPC request.
	 * @param error the failure
	 * @param request the request that failed
	 * @param context the transport context for the request
	 * @return a non-null JSON-RPC error
	 * @since 2.0.1
	 */
	McpSchema.JSONRPCResponse.JSONRPCError handleError(Throwable error, McpSchema.JSONRPCRequest request,
			McpTransportContext context);

	/**
	 * Handles a failure while processing a JSON-RPC notification.
	 * @param error the failure
	 * @param notification the notification that failed
	 * @param context the transport context for the notification
	 * @return a non-null JSON-RPC error
	 * @since 2.0.1
	 */
	McpSchema.JSONRPCResponse.JSONRPCError handleError(Throwable error, McpSchema.JSONRPCNotification notification,
			McpTransportContext context);

}
