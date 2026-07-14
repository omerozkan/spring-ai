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

package org.springframework.ai.mcp.server;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.stream.Stream;

import io.modelcontextprotocol.AbstractStatelessIntegrationTests;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.McpJsonDefaults;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpServer.StatelessAsyncSpecification;
import io.modelcontextprotocol.server.McpServer.StatelessSyncSpecification;
import io.modelcontextprotocol.server.McpStatelessServerHandler;
import io.modelcontextprotocol.spec.McpSchema;
import org.apache.catalina.LifecycleException;
import org.apache.catalina.LifecycleState;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.provider.Arguments;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

import org.springframework.ai.mcp.client.webflux.transport.WebClientStreamableHttpTransport;
import org.springframework.ai.mcp.server.webmvc.transport.DefaultMcpErrorHandler;
import org.springframework.ai.mcp.server.webmvc.transport.McpErrorHandler;
import org.springframework.ai.mcp.server.webmvc.transport.WebMvcStatelessServerTransport;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.servlet.config.annotation.EnableWebMvc;
import org.springframework.web.servlet.function.RouterFunction;
import org.springframework.web.servlet.function.ServerResponse;

import static org.assertj.core.api.Assertions.assertThat;

@Timeout(15)
class WebMvcStatelessIT extends AbstractStatelessIntegrationTests {

	private static final String MESSAGE_ENDPOINT = "/mcp/message";

	private WebMvcStatelessServerTransport mcpServerTransport;

	static Stream<Arguments> clientsForTesting() {
		return Stream.of(Arguments.of("httpclient"), Arguments.of("webflux"));
	}

	private TomcatTestUtil.TomcatServer tomcatServer;

	@Override
	protected StatelessAsyncSpecification prepareAsyncServerBuilder() {
		return McpServer.async(this.mcpServerTransport);
	}

	@Override
	protected StatelessSyncSpecification prepareSyncServerBuilder() {
		return McpServer.sync(this.mcpServerTransport);
	}

	@Override
	protected void prepareClients(int port, String mcpEndpoint) {

		clientBuilders.put("httpclient", McpClient
			.sync(HttpClientStreamableHttpTransport.builder("http://127.0.0.1:" + port).endpoint(mcpEndpoint).build())
			.requestTimeout(Duration.ofHours(10)));

		clientBuilders.put("webflux",
				McpClient
					.sync(WebClientStreamableHttpTransport
						.builder(WebClient.builder().baseUrl("http://127.0.0.1:" + port))
						.endpoint(mcpEndpoint)
						.build())
					.requestTimeout(Duration.ofHours(10)));
	}

	@BeforeEach
	public void before() {

		this.tomcatServer = TomcatTestUtil.createTomcatServer("", 0, TestConfig.class);

		try {
			this.tomcatServer.tomcat().start();
			assertThat(this.tomcatServer.tomcat().getServer().getState()).isEqualTo(LifecycleState.STARTED);
		}
		catch (Exception e) {
			throw new RuntimeException("Failed to start Tomcat", e);
		}

		int port = this.tomcatServer.tomcat().getConnector().getLocalPort();
		prepareClients(port, MESSAGE_ENDPOINT);

		// Get the transport from Spring context
		this.mcpServerTransport = this.tomcatServer.appContext().getBean(WebMvcStatelessServerTransport.class);

	}

	@AfterEach
	public void after() {
		reactor.netty.http.HttpResources.disposeLoopsAndConnections();
		if (this.mcpServerTransport != null) {
			this.mcpServerTransport.closeGracefully().block();
		}
		Schedulers.shutdownNow();
		if (this.tomcatServer.appContext() != null) {
			this.tomcatServer.appContext().close();
		}
		if (this.tomcatServer.tomcat() != null) {
			try {
				this.tomcatServer.tomcat().stop();
				this.tomcatServer.tomcat().destroy();
			}
			catch (LifecycleException e) {
				throw new RuntimeException("Failed to stop Tomcat", e);
			}
		}
	}

	@Test
	void requestHandlingFailureReturnsSafeJsonRpcError() throws Exception {
		this.mcpServerTransport.setMcpHandler(new FailingRequestHandler());

		HttpResponse<String> response = post("""
				{"jsonrpc":"2.0","id":"request-id","method":"test"}
				""");

		assertThat(response.statusCode()).isEqualTo(500);
		assertThat(response.headers().firstValue("Content-Type"))
			.hasValueSatisfying(contentType -> assertThat(contentType).startsWith("application/json"));
		assertThat(readErrorResponse(response)).isEqualTo(new JsonRpcErrorResponse("2.0", "request-id",
				new JsonRpcError(-32603, "Failed to handle request", null)));
	}

	@Test
	void notificationHandlingFailureReturnsSafeIdlessJsonRpcError() throws Exception {
		this.mcpServerTransport.setMcpHandler(new FailingNotificationHandler());

		HttpResponse<String> response = post(new McpSchema.JSONRPCNotification("notifications/test"));

		assertThat(response.statusCode()).isEqualTo(500);
		assertThat(response.headers().firstValue("Content-Type"))
			.hasValueSatisfying(contentType -> assertThat(contentType).startsWith("application/json"));
		assertThat(readErrorResponse(response)).isEqualTo(
				new JsonRpcErrorResponse("2.0", null, new JsonRpcError(-32603, "Failed to handle notification", null)));
	}

	@Test
	void customErrorHandlerIsUsedAndFallsBackWhenItFails() throws Exception {
		TestMcpErrorHandler errorHandler = this.tomcatServer.appContext().getBean(TestMcpErrorHandler.class);
		this.mcpServerTransport.setMcpHandler(new FailingRequestHandler());

		errorHandler.setDelegate(new McpErrorHandler() {
			@Override
			public McpSchema.JSONRPCResponse.JSONRPCError handleError(Throwable error, McpSchema.JSONRPCRequest request,
					McpTransportContext context) {
				return new McpSchema.JSONRPCResponse.JSONRPCError(-32000, "Custom error");
			}

			@Override
			public McpSchema.JSONRPCResponse.JSONRPCError handleError(Throwable error,
					McpSchema.JSONRPCNotification notification, McpTransportContext context) {
				return new McpSchema.JSONRPCResponse.JSONRPCError(-32000, "Custom error");
			}
		});

		assertThat(readErrorResponse(post(new McpSchema.JSONRPCRequest("test", "request-id"))))
			.isEqualTo(new JsonRpcErrorResponse("2.0", "request-id", new JsonRpcError(-32000, "Custom error", null)));

		errorHandler.setDelegate(new FailingErrorHandler());

		HttpResponse<String> requestResponse = post(new McpSchema.JSONRPCRequest("test", "request-id"));
		assertThat(requestResponse.statusCode()).isEqualTo(500);
		assertThat(readErrorResponse(requestResponse)).isEqualTo(new JsonRpcErrorResponse("2.0", "request-id",
				new JsonRpcError(-32603, "Failed to handle request", null)));

		this.mcpServerTransport.setMcpHandler(new FailingNotificationHandler());

		HttpResponse<String> notificationResponse = post(new McpSchema.JSONRPCNotification("notifications/test"));
		assertThat(notificationResponse.statusCode()).isEqualTo(500);
		assertThat(readErrorResponse(notificationResponse)).isEqualTo(
				new JsonRpcErrorResponse("2.0", null, new JsonRpcError(-32603, "Failed to handle notification", null)));
	}

	private HttpResponse<String> post(String body) throws Exception {
		int port = this.tomcatServer.tomcat().getConnector().getLocalPort();
		HttpRequest request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + MESSAGE_ENDPOINT))
			.header("Accept", "application/json, text/event-stream")
			.header("Content-Type", "application/json")
			.POST(HttpRequest.BodyPublishers.ofString(body))
			.build();
		return HttpClient.newHttpClient().send(request, HttpResponse.BodyHandlers.ofString());
	}

	private HttpResponse<String> post(McpSchema.JSONRPCMessage message) throws Exception {
		return post(McpJsonDefaults.getMapper().writeValueAsString(message));
	}

	private JsonRpcErrorResponse readErrorResponse(HttpResponse<String> response) throws Exception {
		return McpJsonDefaults.getMapper().readValue(response.body(), JsonRpcErrorResponse.class);
	}

	private record JsonRpcErrorResponse(String jsonrpc, Object id, JsonRpcError error) {
	}

	private record JsonRpcError(Integer code, String message, Object data) {
	}

	private static final class FailingRequestHandler implements McpStatelessServerHandler {

		@Override
		public Mono<McpSchema.JSONRPCResponse> handleRequest(McpTransportContext transportContext,
				McpSchema.JSONRPCRequest request) {
			return Mono.error(new IllegalStateException("sensitive request failure"));
		}

		@Override
		public Mono<Void> handleNotification(McpTransportContext transportContext,
				McpSchema.JSONRPCNotification notification) {
			return Mono.empty();
		}

	}

	private static final class FailingNotificationHandler implements McpStatelessServerHandler {

		@Override
		public Mono<McpSchema.JSONRPCResponse> handleRequest(McpTransportContext transportContext,
				McpSchema.JSONRPCRequest request) {
			return Mono.just(McpSchema.JSONRPCResponse.result(request.id(), "result"));
		}

		@Override
		public Mono<Void> handleNotification(McpTransportContext transportContext,
				McpSchema.JSONRPCNotification notification) {
			return Mono.error(new IllegalStateException("sensitive notification failure"));
		}

	}

	static final class TestMcpErrorHandler implements McpErrorHandler {

		private McpErrorHandler delegate = new DefaultMcpErrorHandler();

		void setDelegate(McpErrorHandler delegate) {
			this.delegate = delegate;
		}

		@Override
		public McpSchema.JSONRPCResponse.JSONRPCError handleError(Throwable error, McpSchema.JSONRPCRequest request,
				McpTransportContext context) {
			return this.delegate.handleError(error, request, context);
		}

		@Override
		public McpSchema.JSONRPCResponse.JSONRPCError handleError(Throwable error,
				McpSchema.JSONRPCNotification notification, McpTransportContext context) {
			return this.delegate.handleError(error, notification, context);
		}

	}

	private static final class FailingErrorHandler implements McpErrorHandler {

		@Override
		public McpSchema.JSONRPCResponse.JSONRPCError handleError(Throwable error, McpSchema.JSONRPCRequest request,
				McpTransportContext context) {
			throw new IllegalStateException("error handler failure");
		}

		@Override
		public McpSchema.JSONRPCResponse.JSONRPCError handleError(Throwable error,
				McpSchema.JSONRPCNotification notification, McpTransportContext context) {
			return null;
		}

	}

	@Configuration
	@EnableWebMvc
	static class TestConfig {

		@Bean
		public TestMcpErrorHandler mcpErrorHandler() {
			return new TestMcpErrorHandler();
		}

		@Bean
		public WebMvcStatelessServerTransport webMvcStatelessServerTransport(TestMcpErrorHandler errorHandler) {

			return WebMvcStatelessServerTransport.builder()
				.messageEndpoint(MESSAGE_ENDPOINT)
				.errorHandler(errorHandler)
				.build();

		}

		@Bean
		public RouterFunction<ServerResponse> routerFunction(WebMvcStatelessServerTransport statelessServerTransport) {
			return statelessServerTransport.getRouterFunction();
		}

	}

}
