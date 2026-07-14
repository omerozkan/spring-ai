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
 * Default error handler that prevents internal exception details from being exposed to
 * clients.
 *
 * @author Omer Ozkan
 * @since 2.0.1
 */
public final class DefaultMcpErrorHandler implements McpErrorHandler {

	@Override
	public McpSchema.JSONRPCResponse.JSONRPCError handleError(Throwable error, McpSchema.JSONRPCRequest request,
			McpTransportContext context) {
		return new McpSchema.JSONRPCResponse.JSONRPCError(McpSchema.ErrorCodes.INTERNAL_ERROR,
				"Failed to handle request");
	}

	@Override
	public McpSchema.JSONRPCResponse.JSONRPCError handleError(Throwable error,
			McpSchema.JSONRPCNotification notification, McpTransportContext context) {
		return new McpSchema.JSONRPCResponse.JSONRPCError(McpSchema.ErrorCodes.INTERNAL_ERROR,
				"Failed to handle notification");
	}

}
