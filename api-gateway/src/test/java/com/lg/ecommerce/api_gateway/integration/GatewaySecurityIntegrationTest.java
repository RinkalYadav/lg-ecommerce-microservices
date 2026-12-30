package com.lg.ecommerce.api_gateway.integration;

import com.lg.ecommerce.api_gateway.security.JwtTestTokens;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class GatewaySecurityIntegrationTest {

    private static final AtomicInteger DOWNSTREAM_REQUESTS =
            new AtomicInteger();

    private static final AtomicInteger DOWNSTREAM_STATUS =
            new AtomicInteger(200);

    private static final AtomicReference<ReceivedRequest> LAST_REQUEST =
            new AtomicReference<>();

    private static final AtomicBoolean CLOSE_WITHOUT_RESPONSE =
            new AtomicBoolean(false);

    private static final HttpServer DOWNSTREAM = startDownstream();

    private final HttpClient client = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(5))
            .followRedirects(HttpClient.Redirect.NEVER)
            .build();

    @LocalServerPort
    private int port;

    @DynamicPropertySource
    static void registerMockService(DynamicPropertyRegistry registry) {
        registry.add("jwt.secret", () -> JwtTestTokens.SECRET);
        registry.add("jwt.issuer", () -> JwtTestTokens.ISSUER);
        registry.add("spring.cloud.discovery.client.simple.instances.payment-service[0].uri",
                () -> "http://127.0.0.1:" + DOWNSTREAM.getAddress().getPort());
        registry.add("spring.cloud.discovery.client.simple.instances.order-service[0].uri",
                () -> "http://127.0.0.1:" + DOWNSTREAM.getAddress().getPort());
        registry.add("spring.cloud.discovery.client.simple.instances.cart-service[0].uri",
                () -> "http://127.0.0.1:" + DOWNSTREAM.getAddress().getPort());
        registry.add("spring.cloud.discovery.client.simple.instances.inventory-service[0].uri",
                () -> "http://127.0.0.1:" + DOWNSTREAM.getAddress().getPort());
        // Test the real lb://user-service route, without a live Eureka server.
        registry.add(
                "spring.cloud.discovery.client.simple.instances.user-service[0].uri",
                () -> "http://127.0.0.1:" + DOWNSTREAM.getAddress().getPort());
        registry.add(
                "spring.cloud.discovery.client.simple.instances.product-service[0].uri",
                () -> "http://127.0.0.1:" +
                        DOWNSTREAM.getAddress().getPort()
        );
    }

    @Test
    void inventoryAvailabilityPublic() throws Exception {
        var r=send("GET","/api/inventory/101/availability?quantity=2",null);
        assertThat(r.statusCode()).isEqualTo(200);
        assertThat(DOWNSTREAM_REQUESTS.get()).isEqualTo(1);
        assertThat(LAST_REQUEST.get().path()).isEqualTo("/api/inventory/101/availability?quantity=2");
    }

    @ParameterizedTest
    @ValueSource(strings={"/api/inventory","/api/inventory/101/stock/add","/api/inventory/101/stock/remove","/api/inventory/my-inventory","/api/inventory/admin"})
    void inventoryProtectedWithoutToken(String path) throws Exception {
        assertUnauthorized(send(path.equals("/api/inventory")||path.contains("/stock/")?"POST":"GET",path,path.equals("/api/inventory")||path.contains("/stock/")?"{}":null));
    }

    @ParameterizedTest
    @ValueSource(strings={"/api/inventory/internal/reservations","/api/products/internal/101/inventory-metadata"})
    void inventoryInternalRoutesBlocked(String path) throws Exception {
        String method=path.contains("/reservations")?"POST":"GET";
        var r=send(method,path,method.equals("POST")?"{}":null,"Authorization","Bearer "+JwtTestTokens.valid());
        assertThat(r.statusCode()).isEqualTo(403);
        assertThat(DOWNSTREAM_REQUESTS.get()).isZero();
    }

    @Test
    void inventoryForwardsBearerAndSanitizesIdentity() throws Exception {
        String bearer="Bearer "+JwtTestTokens.valid();
        var r=send("GET","/api/inventory/my-inventory",null,"Authorization",bearer,"X-User-Id","999","X-User-Role","ADMIN");
        assertThat(r.statusCode()).isEqualTo(200);
        assertThat(LAST_REQUEST.get().authorization()).isEqualTo(bearer);
        assertIdentityHeadersAbsent();
    }

    @Test
    void inventoryRejectsInvalidJwt() throws Exception {
        assertUnauthorized(send("GET","/api/inventory/admin",null,"Authorization","Bearer "+JwtTestTokens.tampered()));
    }

    @ParameterizedTest
    @ValueSource(strings={"/api/cart","/api/cart/total","/api/cart/items/9"})
    void cartRoutesRequireAuthentication(String path) throws Exception {
        assertUnauthorized(send("GET",path,null));
    }

    @Test
    void cartRejectsInvalidJwt() throws Exception {
        assertUnauthorized(send("POST","/api/cart/items","{}","Authorization","Bearer "+JwtTestTokens.tampered()));
    }

    @ParameterizedTest
    @ValueSource(strings={"/api/cart","/api/cart/total","/api/cart/test"})
    void cartRoutesForwardOriginalCustomerToken(String path) throws Exception {
        String bearer="Bearer "+JwtTestTokens.role("CUSTOMER");
        var r=send("GET",path,null,"Authorization",bearer,"X-User-Id","999","X-User-Email","spoof@example.test","X-User-Role","ADMIN");
        assertThat(r.statusCode()).isEqualTo(200);
        assertThat(DOWNSTREAM_REQUESTS.get()).isEqualTo(1);
        assertThat(LAST_REQUEST.get().path()).isEqualTo(path);
        assertThat(LAST_REQUEST.get().authorization()).isEqualTo(bearer);
        assertIdentityHeadersAbsent();
    }

    @Test
    void cartMutationRoutePreservesBodyAndBearer() throws Exception {
        String bearer="Bearer "+JwtTestTokens.role("CUSTOMER");
        String body="""
            {"productId":101,"quantity":2}
            """;
        var r=send("POST","/api/cart/items",body,"Authorization",bearer,"Idempotency-Key","cart-test-key");
        assertThat(r.statusCode()).isEqualTo(200);
        assertThat(LAST_REQUEST.get().path()).isEqualTo("/api/cart/items");
        assertThat(LAST_REQUEST.get().method()).isEqualTo("POST");
        assertThat(LAST_REQUEST.get().body()).isEqualTo(body);
        assertThat(LAST_REQUEST.get().authorization()).isEqualTo(bearer);
    }

    @ParameterizedTest
    @ValueSource(strings={"/api/orders","/api/orders/test","/api/orders/LG-20261223-ABC/history"})
    void orderRoutesProtectedAndForwardBearer(String path)throws Exception{
        assertUnauthorized(send("GET",path,null));
        String bearer="Bearer "+JwtTestTokens.role("CUSTOMER");
        var r=send("GET",path,null,"Authorization",bearer,"X-User-Id","999","X-User-Role","ADMIN");
        assertThat(r.statusCode()).isEqualTo(200);
        assertThat(LAST_REQUEST.get().authorization()).isEqualTo(bearer);
        assertThat(LAST_REQUEST.get().path()).isEqualTo(path);assertIdentityHeadersAbsent();
    }
    @Test void orderMutationAndInternalRestrictions()throws Exception{
        assertUnauthorized(send("POST","/api/orders/checkout","{}","Authorization","Bearer "+JwtTestTokens.tampered()));
        String bearer="Bearer "+JwtTestTokens.role("CUSTOMER");
        var result=send("POST","/api/orders/checkout","{}", "Authorization",bearer,"Idempotency-Key","checkout");
        assertThat(result.statusCode()).isEqualTo(200);assertThat(LAST_REQUEST.get().body()).isEqualTo("{}");
        int prior=DOWNSTREAM_REQUESTS.get();
        for(String path:java.util.List.of("/api/orders/internal","/api/orders/internal/confirm","/api/inventory/internal/reservations/abort")){
            var blocked=send("POST",path,"{}","Authorization",bearer);assertThat(blocked.statusCode()).isEqualTo(403);
        }
        assertThat(DOWNSTREAM_REQUESTS.get()).isEqualTo(prior);
    }

    @Test void sprint8PaymentWebhookAndInternalRestrictions()throws Exception{
        assertUnauthorized(send("GET","/api/payments",null));
        assertUnauthorized(send("POST","/api/payments/webhooks/razorpay/extra","{}"));
        String body="{\"event\": \"payment.captured\"}";
        var hook=send("POST","/api/payments/webhooks/razorpay",body,"X-Razorpay-Signature","test-signature");
        assertThat(hook.statusCode()).isEqualTo(200);assertThat(LAST_REQUEST.get().body()).isEqualTo(body);
        String bearer="Bearer "+JwtTestTokens.role("CUSTOMER");
        assertThat(send("GET","/api/payments",null,"Authorization",bearer).statusCode()).isEqualTo(200);
        for(String path:java.util.List.of("/api/payments/internal/test","/api/cart/internal/cleanup","/api/orders/internal/test/capture"))
            assertThat(send("POST",path,"{}","Authorization",bearer).statusCode()).isEqualTo(403);
    }

    @BeforeEach
    void resetMock() {
        DOWNSTREAM_REQUESTS.set(0);
        DOWNSTREAM_STATUS.set(200);
        LAST_REQUEST.set(null);
        CLOSE_WITHOUT_RESPONSE.set(false);
    }

    @AfterAll
    static void stopDownstream() {
        DOWNSTREAM.stop(0);
    }

    @Test
    void shouldForwardPublicRegistrationWithoutTokenAndPreserveBody()
            throws Exception {

        DOWNSTREAM_STATUS.set(201);

        String body = "{\"email\":\"rahul@example.com\"}";
        HttpResponse<String> response = send(
                "POST", "/api/users/register", body);

        assertThat(response.statusCode()).isEqualTo(201);
        assertThat(DOWNSTREAM_REQUESTS.get()).isEqualTo(1);
        assertThat(LAST_REQUEST.get().path())
                .isEqualTo("/api/users/register");
        assertThat(LAST_REQUEST.get().method()).isEqualTo("POST");
        assertThat(LAST_REQUEST.get().body()).isEqualTo(body);
        assertThat(LAST_REQUEST.get().authorization()).isNull();
    }

    @Test
    void shouldForwardPublicLoginWithoutToken() throws Exception {

        HttpResponse<String> response = send(
                "POST", "/api/users/login", "{}");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(DOWNSTREAM_REQUESTS.get()).isEqualTo(1);
        assertThat(LAST_REQUEST.get().path())
                .isEqualTo("/api/users/login");
    }

    @Test
    void shouldStripIdentityHeadersOnPublicRoutes() throws Exception {

        HttpResponse<String> response = send(
                "POST", "/api/users/login", "{}",
                "x-user-ID", "1",
                "X-USER-EMAIL", "admin@example.com",
                "x-User-Role", "ADMIN");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(DOWNSTREAM_REQUESTS.get()).isEqualTo(1);
        assertIdentityHeadersAbsent();
    }

    @Test
    void shouldAllowPublicLoginWithStaleBearerHeader() throws Exception {
        HttpResponse<String> response = send(
                "POST", "/api/users/login", "{}",
                "Authorization", "Bearer expired-or-invalid");

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(DOWNSTREAM_REQUESTS.get()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/users/test", "/api/customers/dashboard",
            "/api/sellers/dashboard", "/api/admin/dashboard"})
    void shouldRejectMissingBearerTokenWithoutForwarding(String path)
            throws Exception {
        assertUnauthorized(send("GET", path, null));
    }

    @ParameterizedTest
    @MethodSource("invalidHeaders")
    void shouldRejectInvalidBearerTokenWithoutForwarding(String header)
            throws Exception {
        assertUnauthorized(send("GET", "/api/users/test", null,
                "Authorization", header));
    }

    static Stream<String> invalidHeaders() {
        return Stream.of(
                "Basic dGVzdDp0ZXN0",
                "Bearer",
                "Bearer not-a-jwt",
                "Bearer one two",
                "Bearer " + JwtTestTokens.expired(),
                "Bearer " + JwtTestTokens.tampered(),
                "Bearer " + JwtTestTokens.wrongKey(),
                "Bearer " + JwtTestTokens.wrongIssuer(),
                "Bearer " + JwtTestTokens.wrongAlgorithm(),
                "Bearer " + JwtTestTokens.builder().compact(),
                "Bearer " + JwtTestTokens.sign(
                        JwtTestTokens.builderWithout("role")),
                "Bearer " + JwtTestTokens.sign(
                        JwtTestTokens.builderWithout("sub")),
                "Bearer " + JwtTestTokens.sign(
                        JwtTestTokens.builderWithout("exp")),
                "Bearer " + JwtTestTokens.sign(
                        JwtTestTokens.builderWithout("iat")),
                "Bearer " + JwtTestTokens.sign(
                        JwtTestTokens.builderWithout("iss")),
                "Bearer " + JwtTestTokens.valid() + ", Bearer "
                        + JwtTestTokens.valid());
    }

    @Test
    void shouldRejectDuplicateAuthorizationHeaders() throws Exception {
        assertUnauthorized(send("GET", "/api/users/test", null,
                "Authorization", "Bearer " + JwtTestTokens.valid(),
                "Authorization", "Bearer " + JwtTestTokens.valid()));
    }

    @Test
    void shouldNotTreatGetLoginAsPublic() throws Exception {
        assertUnauthorized(send("GET", "/api/users/login", null));
    }

    @Test
    void shouldNotTreatPostHealthAsPublic() throws Exception {
        assertUnauthorized(send("POST", "/actuator/health", "{}"));
    }

    @Test
    void shouldNotTreatLoginSubpathAsPublic() throws Exception {
        assertUnauthorized(send("POST", "/api/users/login/extra", "{}"));
    }

    @Test
    void shouldForwardValidBearerAndPreserveOriginalHeaderAndQuery()
            throws Exception {

        String bearer = "bEaReR " + JwtTestTokens.valid();

        HttpResponse<String> response = send(
                "GET", "/api/users/test?source=postman", null,
                "Authorization", bearer);

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(DOWNSTREAM_REQUESTS.get()).isEqualTo(1);
        assertThat(LAST_REQUEST.get().path())
                .isEqualTo("/api/users/test?source=postman");
        assertThat(LAST_REQUEST.get().authorization()).isEqualTo(bearer);
        assertThat(response.headers().firstValue("Set-Cookie")).isEmpty();
    }

    @ParameterizedTest
    @MethodSource("matchingRoles")
    void shouldRouteEachDashboard(String role, String path)
            throws Exception {

        HttpResponse<String> response = send(
                "GET", path, null,
                "Authorization", "Bearer " + JwtTestTokens.role(role));

        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(DOWNSTREAM_REQUESTS.get()).isEqualTo(1);
        assertThat(LAST_REQUEST.get().path()).isEqualTo(path);
    }

    static Stream<Arguments> matchingRoles() {
        return Stream.of(
                Arguments.of("CUSTOMER", "/api/customers/dashboard"),
                Arguments.of("SELLER", "/api/sellers/dashboard"),
                Arguments.of("ADMIN", "/api/admin/dashboard"));
    }

    @ParameterizedTest
    @MethodSource("crossRoles")
    void shouldDelegateRoleDecisionsAndPreserveDownstream403(
            String role, String path) throws Exception {

        // The mock returns 403. The test proves the gateway forwarded
        // the request and preserved the response; real RBAC is tested
        // separately in User Service and Postman.
        DOWNSTREAM_STATUS.set(403);
        HttpResponse<String> response = send(
                "GET", path, null,
                "Authorization", "Bearer " + JwtTestTokens.role(role));

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(response.body()).isEqualTo("{\"message\":\"mock downstream\"}");
        assertThat(DOWNSTREAM_REQUESTS.get()).isEqualTo(1);
    }

    static Stream<Arguments> crossRoles() {
        return Stream.of(
                Arguments.of("CUSTOMER", "/api/sellers/dashboard"),
                Arguments.of("CUSTOMER", "/api/admin/dashboard"),
                Arguments.of("SELLER", "/api/customers/dashboard"),
                Arguments.of("SELLER", "/api/admin/dashboard"),
                Arguments.of("ADMIN", "/api/customers/dashboard"),
                Arguments.of("ADMIN", "/api/sellers/dashboard"));
    }

    @Test
    void shouldStripSpoofedIdentityHeadersBeforeForwarding() throws Exception {

        String bearer = "Bearer " + JwtTestTokens.role("CUSTOMER");
        DOWNSTREAM_STATUS.set(403);

        HttpResponse<String> response = send(
                "GET", "/api/admin/dashboard", null,
                "Authorization", bearer,
                "x-user-ID", "1",
                "X-USER-EMAIL", "admin@example.com",
                "X-User-Role", "ADMIN",
                "X-USER-ROLE", "SELLER");

        assertThat(response.statusCode()).isEqualTo(403);
        assertThat(DOWNSTREAM_REQUESTS.get()).isEqualTo(1);
        assertThat(LAST_REQUEST.get().authorization()).isEqualTo(bearer);
        assertIdentityHeadersAbsent();
    }

    @ParameterizedTest
    @ValueSource(ints = {400, 401, 403, 500, 503})
    void shouldPreserveDownstreamStatusAndBody(int status)
            throws Exception {

        DOWNSTREAM_STATUS.set(status);
        HttpResponse<String> response = send(
                "GET", "/api/users/test", null,
                "Authorization", "Bearer " + JwtTestTokens.valid());

        assertThat(response.statusCode()).isEqualTo(status);
        assertThat(response.body()).isEqualTo("{\"message\":\"mock downstream\"}");
        assertThat(DOWNSTREAM_REQUESTS.get()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/actuator/health", "/actuator/health/liveness",
            "/actuator/health/readiness"})
    void shouldKeepHealthEndpointsPublic(String path) throws Exception {

        HttpResponse<String> response = send("GET", path, null);
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(DOWNSTREAM_REQUESTS.get()).isZero();
    }

    @Test
    void shouldProtectActuatorInfo() throws Exception {
        assertUnauthorized(send("GET", "/actuator/info", null));

        HttpResponse<String> response = send("GET", "/actuator/info", null,
                "Authorization", "Bearer " + JwtTestTokens.valid());
        assertThat(response.statusCode()).isEqualTo(200);
        assertThat(DOWNSTREAM_REQUESTS.get()).isZero();
    }

    @Test
    void shouldRequireTokenOnEveryProtectedRequest() throws Exception {

        HttpResponse<String> first = send("GET", "/api/users/test", null,
                "Authorization", "Bearer " + JwtTestTokens.valid());

        assertThat(first.statusCode()).isEqualTo(200);
        assertThat(first.headers().firstValue("Set-Cookie")).isEmpty();

        HttpResponse<String> second = send("GET", "/api/users/test", null);
        assertThat(second.statusCode()).isEqualTo(401);
        assertThat(DOWNSTREAM_REQUESTS.get()).isEqualTo(1);
    }

    @Test
    void shouldPreservePathWithoutRewritingToDownstreamActuator() throws Exception {

        DOWNSTREAM_STATUS.set(404);
        HttpResponse<String> response = send(
                "GET", "/api/users/actuator/info", null,
                "Authorization", "Bearer " + JwtTestTokens.valid());

        // /api/users/** preserves the given path. It never rewrites
        // /api/users/actuator/info into /actuator/info.
        assertThat(response.statusCode()).isEqualTo(404);
        assertThat(LAST_REQUEST.get().path())
                .isEqualTo("/api/users/actuator/info");
    }

    @Test
    void shouldNotConvertDownstreamConnectionFailureToUnauthorized()
            throws Exception {

        CLOSE_WITHOUT_RESPONSE.set(true);

        HttpResponse<String> response = send(
                "GET", "/api/users/test", null,
                "Authorization", "Bearer " + JwtTestTokens.valid());

        assertThat(response.statusCode()).isBetween(500, 599);
        assertThat(DOWNSTREAM_REQUESTS.get()).isGreaterThanOrEqualTo(1);
    }

    private void assertUnauthorized(HttpResponse<String> response) {
        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.body())
                .isEqualTo("{\"message\":\"Invalid or expired access token\"}");
        assertThat(response.headers().firstValue("WWW-Authenticate"))
                .contains("Bearer");
        assertThat(response.headers().firstValue("Content-Type")
                .orElse("")).startsWith("application/json");
        assertThat(DOWNSTREAM_REQUESTS.get()).isZero();
    }

    private void assertIdentityHeadersAbsent() {
        assertThat(LAST_REQUEST.get().userId()).isNull();
        assertThat(LAST_REQUEST.get().userEmail()).isNull();
        assertThat(LAST_REQUEST.get().userRole()).isNull();
    }

    private HttpResponse<String> send(
            String method, String path, String body, String... headers)
            throws IOException, InterruptedException {

        HttpRequest.Builder request = HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + port + path))
                .timeout(Duration.ofSeconds(15))
                .method(method, body == null
                        ? HttpRequest.BodyPublishers.noBody()
                        : HttpRequest.BodyPublishers.ofString(body));

        if (body != null) {
            request.header("Content-Type", "application/json");
        }
        if (headers.length > 0) {
            request.headers(headers);
        }

        return client.send(request.build(),
                HttpResponse.BodyHandlers.ofString());
    }

    private static HttpServer startDownstream() {
        try {
            HttpServer server = HttpServer.create(
                    new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/", GatewaySecurityIntegrationTest::handle);
            server.start();
            return server;
        } catch (IOException exception) {
            throw new IllegalStateException(
                    "Cannot start mock downstream HTTP server", exception);
        }
    }

    private static void handle(HttpExchange exchange) throws IOException {
        try (exchange) {
            DOWNSTREAM_REQUESTS.incrementAndGet();
            var headers = exchange.getRequestHeaders();
            String body = new String(exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8);

            LAST_REQUEST.set(new ReceivedRequest(
                    exchange.getRequestMethod(),
                    exchange.getRequestURI().toString(),
                    headers.getFirst("Authorization"),
                    headers.getFirst("X-User-Id"),
                    headers.getFirst("X-User-Email"),
                    headers.getFirst("X-User-Role"),
                    body));

            if (CLOSE_WITHOUT_RESPONSE.get()) {
                return; // Closing the exchange without headers simulates I/O failure.
            }

            byte[] response = "{\"message\":\"mock downstream\"}"
                    .getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders()
                    .set("Content-Type", "application/json");
            exchange.sendResponseHeaders(DOWNSTREAM_STATUS.get(), response.length);
            exchange.getResponseBody().write(response);
        }
    }

    private record ReceivedRequest(
            String method, String path, String authorization,
            String userId, String userEmail, String userRole, String body) {
    }

    @ParameterizedTest
    @ValueSource(strings = {"CUSTOMER", "SELLER", "ADMIN"})
    void shouldBlockInternalEurekaRoute(String role)
            throws Exception {

        HttpResponse<String> response = send(
                "GET", "/eureka-test/", null,
                "Authorization",
                "Bearer " + JwtTestTokens.role(role));

        assertThat(response.statusCode()).isEqualTo(403);
    }
    @Test
    void shouldPreserveRegistration503WithoutRetry()
            throws Exception {

        DOWNSTREAM_STATUS.set(503);

        HttpResponse<String> response = send(
                "POST", "/api/users/register",
                "{\"email\":\"retry.test@example.com\"}");

        assertThat(response.statusCode()).isEqualTo(503);
        assertThat(DOWNSTREAM_REQUESTS.get()).isEqualTo(1);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/products",
            "/api/products/search",
            "/api/products/12",
            "/api/categories",
            "/api/categories/12"
    })
    void sprint4PublicCatalogRoutes(String path)
            throws Exception {

        assertThat(send("GET", path, null).statusCode())
                .isEqualTo(200);

        assertThat(LAST_REQUEST.get().path())
                .isEqualTo(path);
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "/api/products/my-products",
            "/api/products/admin",
            "/api/products/test",
            "/api/categories/admin",
            "/api/users/me"
    })
    void sprint4ManagementRoutesRemainProtected(String path)
            throws Exception {

        assertUnauthorized(send("GET", path, null));
    }
    @Test
    void sprint4ProductWriteRequiresTokenAndForwardsOriginalToken()
            throws Exception {

        assertUnauthorized(
                send("POST", "/api/products", "{}")
        );

        String bearer = "Bearer " +
                JwtTestTokens.role("SELLER");

        DOWNSTREAM_STATUS.set(201);

        assertThat(send(
                "POST",
                "/api/products",
                "{}",
                "Authorization", bearer,
                "X-User-Id", "999",
                "x-user-role", "ADMIN",
                "X-User-Email", "fake@example.test"
        ).statusCode()).isEqualTo(201);

        assertThat(LAST_REQUEST.get().path())
                .isEqualTo("/api/products");

        assertThat(LAST_REQUEST.get().authorization())
                .isEqualTo(bearer);

        assertIdentityHeadersAbsent();

        DOWNSTREAM_STATUS.set(403);

        assertThat(send(
                "DELETE",
                "/api/products/12",
                null,
                "Authorization", bearer
        ).statusCode()).isEqualTo(403);
    }
    @Test
    void sprint4InvalidTokenRejectedForManagementRoute()
            throws Exception {

        assertUnauthorized(send(
                "GET",
                "/api/products/admin",
                null,
                "Authorization",
                "Bearer " + JwtTestTokens.tampered()
        ));
    }
    @ParameterizedTest
    @ValueSource(strings = {
            "/api/orders/dev/kafka",
            "/api/orders/dev/kafka/publish",
            "/api/orders/dev/kafka/publish-json"
    })
    void kafkaDevelopmentRoutesBlocked(String path)
            throws Exception {

        var response = send(
                "POST",
                path,
                """
                {"message":"Gateway must block this"}
                """,
                "Authorization",
                "Bearer " + JwtTestTokens.role("CUSTOMER")
        );

        assertThat(response.statusCode()).isEqualTo(403);

        assertThat(DOWNSTREAM_REQUESTS.get()).isZero();
    }
}
