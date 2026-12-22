package com.lg.ecommerce.product.integration;

import com.lg.ecommerce.product.entity.*;
import com.lg.ecommerce.product.repository.*;
import com.lg.ecommerce.product.enums.ProductStatus;
import com.jayway.jsonpath.JsonPath;
import com.sun.net.httpserver.HttpServer;
import io.jsonwebtoken.Jwts;
import jakarta.persistence.*;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.test.context.*;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.http.MediaType;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import java.util.Base64;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CatalogIntegrationTest {
    private static final String PRODUCTS = "/api/products";
    private static final String CATEGORIES = "/api/categories";
    private static final byte[] KEY = new byte[64];
    private static final String ISSUER = "lg-ecommerce-user-service";
    private static final Map<String, String> ACCOUNTS = new ConcurrentHashMap<>();
    private static final AtomicInteger DOWNSTREAM_STATUS = new AtomicInteger(200);
    private static final AtomicReference<String> LAST_TOKEN = new AtomicReference<>();
    private static final HttpServer SERVER = mockUserService();

    static { for (int i = 0; i < KEY.length; i++) KEY[i] = (byte) i; }

    @DynamicPropertySource
    static void discovery(DynamicPropertyRegistry registry) {

        registry.add("jwt.secret",
                () -> Base64.getEncoder().encodeToString(KEY));

        registry.add("jwt.issuer", () -> ISSUER);
        registry.add("inventory.metadata.secret", () -> "YGFiY2RlZmdoaWprbG1ub3BxcnN0dXZ3eHl6e3x9fn8=");
        registry.add("inventory.metadata.issuer", () -> "lg-ecommerce-internal");

        registry.add(
                "spring.cloud.discovery.client.simple.instances.user-service[0].uri",
                () -> "http://127.0.0.1:" + SERVER.getAddress().getPort()
        );
    }

    private static HttpServer mockUserService() {
        try {
            var server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            server.createContext("/api/users/me", exchange -> {
                String header = exchange.getRequestHeaders().getFirst("Authorization");
                LAST_TOKEN.set(header);
                String account = header == null ? null : ACCOUNTS.get(header);
                int status = DOWNSTREAM_STATUS.get();
                if (status == 200 && account == null) status = 401;
                byte[] response = (status == 200 ? account : "{}").getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(status, response.length);
                try (var out = exchange.getResponseBody()) { out.write(response); }
            });
            server.start();
            return server;
        } catch (IOException e) { throw new IllegalStateException(e); }
    }

    @AfterAll static void stopServer() { SERVER.stop(0); }

    @Autowired MockMvc mvc;
    @Autowired CategoryRepository categories;
    @Autowired ProductRepository products;
    @Autowired EntityManagerFactory emf;

    private String admin, seller, seller2, customer;

    @BeforeEach void setup() {
        products.deleteAll();
        categories.deleteAll();
        ACCOUNTS.clear();
        LAST_TOKEN.set(null);
        DOWNSTREAM_STATUS.set(200);
        admin = account(1, "admin@example.test", "ADMIN");
        seller = account(2, "seller@example.test", "SELLER");
        seller2 = account(3, "seller2@example.test", "SELLER");
        customer = account(4, "customer@example.test", "CUSTOMER");
    }

    private static String account(long id, String email, String role) {
        String bearer = "Bearer " + validJwt(email, role);
        ACCOUNTS.put(bearer, profile(id, email, role, true));
        return bearer;
    }

    private static String profile(long id, String email, String role, boolean enabled) {
        return """
                {"id":%d,"email":"%s","role":"%s","enabled":%s}
                """.formatted(id, email, role, enabled);
    }

    private static io.jsonwebtoken.JwtBuilder tokenBuilder(String email, String role) {
        return Jwts.builder().subject(email).claim("role", role).issuer(ISSUER)
                .issuedAt(Date.from(Instant.now().minusSeconds(5)))
                .expiration(Date.from(Instant.now().plusSeconds(600)));
    }

    private static String validJwt(String email, String role) {
        return tokenBuilder(email, role).signWith(new SecretKeySpec(KEY, "HmacSHA256"), Jwts.SIG.HS256).compact();
    }

    private static MockHttpServletRequestBuilder auth(MockHttpServletRequestBuilder request, String bearer) {
        return request.header("Authorization", bearer);
    }

    private static String productJson(long category, String name, String sku, String brand, String price) {
        return """
                {"name":"%s","description":"4K television","sku":"%s","brand":"%s","price":%s,"categoryId":%d,"imageUrl":"https://example.com/tv.jpg"}
                """.formatted(name, sku, brand, price, category);
    }

    private long id(MvcResult result) throws Exception {
        Number id = JsonPath.read(result.getResponse().getContentAsString(), "$.id");
        return id.longValue();
    }

    private long category(String name) throws Exception {
        return id(mvc.perform(auth(post(CATEGORIES), admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\""+name+"\"}")).andExpect(status().isCreated()).andReturn());
    }

    private long product(long category, String owner, String name, String sku, String brand, String price) throws Exception {
        return id(mvc.perform(auth(post(PRODUCTS), owner).contentType(MediaType.APPLICATION_JSON)
                .content(productJson(category,name,sku,brand,price))).andExpect(status().isCreated()).andReturn());
    }

    private String metadataToken(String subject,String audience,String scope) {
        byte[] serviceKey=Base64.getDecoder().decode("YGFiY2RlZmdoaWprbG1ub3BxcnN0dXZ3eHl6e3x9fn8=");
        return "Bearer "+Jwts.builder().issuer("lg-ecommerce-internal").subject(subject)
                .audience().add(audience).and().claim("scope",scope)
                .issuedAt(Date.from(Instant.now().minusSeconds(1))).expiration(Date.from(Instant.now().plusSeconds(60)))
                .signWith(new SecretKeySpec(serviceKey,"HmacSHA256"),Jwts.SIG.HS256).compact();
    }

    @Test void inventoryMetadataRequiresTrustedCredentials() throws Exception {
        long cat=category("Inventory metadata");
        long id=product(cat,seller,"Television","META-1","LG","100.00");
        String path=PRODUCTS+"/internal/"+id+"/inventory-metadata";
        mvc.perform(get(path)).andExpect(status().isUnauthorized());
        mvc.perform(auth(get(path),seller)).andExpect(status().isUnauthorized());
        mvc.perform(auth(get(path),metadataToken("inventory-service","inventory-service","product:inventory-metadata"))).andExpect(status().isUnauthorized());
        mvc.perform(auth(get(path),metadataToken("inventory-service","product-service","other"))).andExpect(status().isUnauthorized());
        String trusted=metadataToken("inventory-service","product-service","product:inventory-metadata");
        mvc.perform(auth(get(path),trusted)).andExpect(status().isOk()).andExpect(jsonPath("$.productId").value(id))
            .andExpect(jsonPath("$.sellerId").value(2)).andExpect(jsonPath("$.categoryActive").value(true));
        mvc.perform(auth(get(PRODUCTS+"/test"),trusted)).andExpect(status().isUnauthorized());
        mvc.perform(auth(get(PRODUCTS+"/internal/999999/inventory-metadata"),trusted)).andExpect(status().isNotFound());
    }

    @Test void healthAndSwagger() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("UP"));
        mvc.perform(get("/actuator/health/liveness")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk()).andExpect(jsonPath("$.paths['/api/products']").exists());
        mvc.perform(auth(get(PRODUCTS+"/test"),seller)).andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Product Service is running"));
        assertEquals(seller, LAST_TOKEN.get());
    }

    @Test void categoryCrudAndConflict() throws Exception {
        long c = category(" Electronics ");
        mvc.perform(get(CATEGORIES+"/"+c)).andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Electronics"));
        mvc.perform(get(CATEGORIES)).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(1));
        mvc.perform(auth(post(CATEGORIES),admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"electronics\"}")).andExpect(status().isConflict());
        mvc.perform(auth(put(CATEGORIES+"/"+c),admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Appliances\"}")).andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Appliances"));
        long p = product(c,seller,"Smart TV","SKU-AA","LG","100.00");
        mvc.perform(auth(delete(CATEGORIES+"/"+c),admin)).andExpect(status().isConflict());
        mvc.perform(auth(delete(PRODUCTS+"/"+p),seller)).andExpect(status().isNoContent());
        mvc.perform(auth(delete(CATEGORIES+"/"+c),admin)).andExpect(status().isNoContent());
        mvc.perform(get(CATEGORIES+"/"+c)).andExpect(status().isNotFound());
        mvc.perform(auth(get(CATEGORIES+"/admin"),admin)).andExpect(status().isOk()).andExpect(jsonPath("$[0].active").value(false));
        mvc.perform(auth(post(PRODUCTS),seller).contentType(MediaType.APPLICATION_JSON)
                .content(productJson(c,"New TV","SKU-BB","LG","100"))).andExpect(status().isBadRequest());
    }

    @Test void productCrudAndOwnershipAndModeration() throws Exception {
        long c = category("Electronics");
        long p = product(c,seller,"Smart TV","sku-aa","LG","45999.00");
        mvc.perform(get(PRODUCTS+"/"+p)).andExpect(status().isOk())
                .andExpect(jsonPath("$.sku").value("SKU-AA")).andExpect(jsonPath("$.sellerId").value(2))
                .andExpect(jsonPath("$.currency").value("INR")).andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.category.name").value("Electronics"));
        String updated = productJson(c,"Smart TV Updated","SKU-BB","LG","39999.00");
        mvc.perform(auth(put(PRODUCTS+"/"+p),seller2).contentType(MediaType.APPLICATION_JSON).content(updated)).andExpect(status().isForbidden());
        mvc.perform(auth(put(PRODUCTS+"/"+p),admin).contentType(MediaType.APPLICATION_JSON).content(updated)).andExpect(status().isForbidden());
        mvc.perform(auth(put(PRODUCTS+"/"+p),seller).contentType(MediaType.APPLICATION_JSON).content(updated))
                .andExpect(status().isOk()).andExpect(jsonPath("$.name").value("Smart TV Updated"));
        mvc.perform(auth(delete(PRODUCTS+"/"+p),seller2)).andExpect(status().isForbidden());
        mvc.perform(auth(patch(PRODUCTS+"/"+p+"/status"),seller2).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"INACTIVE\"}")).andExpect(status().isForbidden());
        mvc.perform(auth(patch(PRODUCTS+"/"+p+"/status"),admin).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"INACTIVE\"}")).andExpect(status().isOk());
        mvc.perform(get(PRODUCTS+"/"+p)).andExpect(status().isNotFound());
        mvc.perform(get(PRODUCTS)).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(auth(get(PRODUCTS+"/my-products"),seller)).andExpect(status().isOk()).andExpect(jsonPath("$.content[0].status").value("INACTIVE"));
        mvc.perform(auth(get(PRODUCTS+"/my-products"),seller2)).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(auth(patch(PRODUCTS+"/"+p+"/status"),seller).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"ACTIVE\"}")).andExpect(status().isOk());
        mvc.perform(auth(delete(PRODUCTS+"/"+p),admin)).andExpect(status().isNoContent());
        mvc.perform(get(PRODUCTS+"/"+p)).andExpect(status().isNotFound());
        mvc.perform(auth(get(PRODUCTS+"/admin"),admin)).andExpect(status().isOk()).andExpect(jsonPath("$.content[0].status").value("DELETED"));
        mvc.perform(auth(patch(PRODUCTS+"/"+p+"/status"),seller).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"ACTIVE\"}")).andExpect(status().isNotFound());
    }

    @Test void skuUniquenessPerSellerAndDbConstraint() throws Exception {
        long c = category("Electronics");
        product(c,seller,"Smart TV","SKU-AA","LG","100.00");
        mvc.perform(auth(post(PRODUCTS),seller).contentType(MediaType.APPLICATION_JSON)
                .content(productJson(c,"Another TV"," sku-aa ","LG","100.00"))).andExpect(status().isConflict());
        product(c,seller2,"Another TV","sku-aa","LG","100.00");
        assertEquals(2, products.count());
        Category saved = categories.findById(c).orElseThrow();
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () ->
                products.saveAndFlush(new Product(2L,"Duplicate","Description","sku-aa","LG",BigDecimal.ONE,saved,null)));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () ->
                categories.saveAndFlush(new Category(" electronics ", null)));
    }

    @Test void searchFiltersPaginationAndSorting() throws Exception {
        long c = category("Electronics");
        product(c,seller,"Cheap TV","TV-A","LG","100.00");
        product(c,seller2,"Expensive TV","TV-B","LG","200.00");
        product(c,seller2,"Other Brand","TV-C","Other","300.00");
        mvc.perform(get(PRODUCTS+"/search").param("keyword"," TELEVISION ").param("brand","lg")
                .param("categoryId",Long.toString(c)).param("minPrice","100").param("maxPrice","200")
                .param("size","1").param("page","0").param("sortBy","price").param("sortDir","asc"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(2))
                .andExpect(jsonPath("$.totalPages").value(2)).andExpect(jsonPath("$.content[0].name").value("Cheap TV"));
        mvc.perform(get(PRODUCTS).param("sortBy","price").param("sortDir","desc").param("size","1").param("page","1"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.content[0].name").value("Expensive TV"));
        mvc.perform(get(PRODUCTS).param("keyword","%")).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(0));
        mvc.perform(get(PRODUCTS).param("sellerId","2")).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(1));
        mvc.perform(get(PRODUCTS).param("keyword","")).andExpect(status().isOk()).andExpect(jsonPath("$.totalElements").value(3));
    }

    @Test void invalidRequests() throws Exception {
        long c = category("Electronics");
        mvc.perform(auth(post(PRODUCTS),seller).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.name").exists());
        mvc.perform(auth(post(PRODUCTS),seller).contentType(MediaType.APPLICATION_JSON)
                .content(productJson(c,"TV","SKU-AA","LG","-10"))).andExpect(status().isBadRequest());
        mvc.perform(auth(post(PRODUCTS),seller).contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest());
        mvc.perform(auth(post(PRODUCTS),seller).contentType(MediaType.APPLICATION_JSON)
                .content(productJson(c,"TV","SKU-AA","LG","10").replace("https://example.com/tv.jpg","file:///etc/passwd")))
                .andExpect(status().isBadRequest());
        mvc.perform(auth(post(PRODUCTS),seller).contentType(MediaType.APPLICATION_JSON)
                .content(productJson(c,"TV","SKU-AA","LG","10").replace("\"name\":","\"sellerId\":99,\"name\":")))
                .andExpect(status().isBadRequest());
        long p=product(c,seller,"Valid TV","TV-AA","LG","10");
        mvc.perform(auth(patch(PRODUCTS+"/"+p+"/status"),seller).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"DELETED\"}")).andExpect(status().isBadRequest());
        mvc.perform(auth(patch(PRODUCTS+"/"+p+"/status"),seller).contentType(MediaType.APPLICATION_JSON)
                .content("{\"status\":\"UNKNOWN\"}")).andExpect(status().isBadRequest());
        for (String[] invalid : List.of(new String[]{"page","-1"},new String[]{"size","101"},new String[]{"sortBy","sellerId"},
                new String[]{"sortDir","bad"},new String[]{"minPrice","-1"},new String[]{"sellerId","0"},new String[]{"status","DELETED"})) {
            mvc.perform(get(PRODUCTS).param(invalid[0],invalid[1])).andExpect(status().isBadRequest());
        }
        mvc.perform(get(PRODUCTS).param("minPrice","10").param("maxPrice","5")).andExpect(status().isBadRequest());
    }

    @Test void roleVerificationFailureAndSpoofing() throws Exception {
        long c = category("Electronics");
        String payload = productJson(c,"TV","SKU-AA","LG","10");
        mvc.perform(post(PRODUCTS).contentType(MediaType.APPLICATION_JSON).content(payload)
                .header("X-User-Id","2").header("X-User-Role","SELLER")).andExpect(status().isUnauthorized());
        mvc.perform(auth(post(PRODUCTS),customer).contentType(MediaType.APPLICATION_JSON).content(payload)
                .header("X-User-Id","2").header("X-User-Role","SELLER")).andExpect(status().isForbidden());
        mvc.perform(auth(post(PRODUCTS),admin).contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isForbidden());
        mvc.perform(auth(post(CATEGORIES),seller).contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"Another\"}")).andExpect(status().isForbidden());
        for (String path : List.of(PRODUCTS+"/my-products",PRODUCTS+"/admin",PRODUCTS+"/test",CATEGORIES+"/admin")) {
            mvc.perform(get(path)).andExpect(status().isUnauthorized());
        }
        ACCOUNTS.put(seller, profile(2,"seller@example.test","CUSTOMER",true));
        mvc.perform(auth(post(PRODUCTS),seller).contentType(MediaType.APPLICATION_JSON).content(payload)).andExpect(status().isForbidden());
        ACCOUNTS.put(seller, profile(2,"seller@example.test","SELLER",false));
        mvc.perform(auth(get(PRODUCTS+"/test"),seller)).andExpect(status().isUnauthorized());
        ACCOUNTS.remove(seller);
        mvc.perform(auth(get(PRODUCTS+"/test"),seller)).andExpect(status().isUnauthorized());
        DOWNSTREAM_STATUS.set(503);
        mvc.perform(auth(get(PRODUCTS+"/test"),seller)).andExpect(status().isServiceUnavailable());
        mvc.perform(get(PRODUCTS)).andExpect(status().isOk());
    }

    @Test void invalidJwtRejectedBeforeDownstream() throws Exception {
        var key = new SecretKeySpec(KEY,"HmacSHA256");
        String valid = validJwt("seller@example.test","SELLER");
        int sig = valid.lastIndexOf('.')+1;
        String tampered = valid.substring(0,sig)+(valid.charAt(sig)=='A'?'B':'A')+valid.substring(sig+1);
        byte[] other = new byte[64]; Arrays.fill(other,(byte)99);
        List<String> tokens = List.of("malformed",tampered,
                tokenBuilder("seller@example.test","SELLER").issuer("wrong").signWith(key,Jwts.SIG.HS256).compact(),
                tokenBuilder("seller@example.test","SELLER").expiration(Date.from(Instant.now().minusSeconds(30))).signWith(key,Jwts.SIG.HS256).compact(),
                tokenBuilder("seller@example.test","SELLER").signWith(new SecretKeySpec(other,"HmacSHA256"),Jwts.SIG.HS256).compact(),
                tokenBuilder("seller@example.test","SELLER").signWith(new SecretKeySpec(KEY,"HmacSHA384"),Jwts.SIG.HS384).compact());
        for (String token : tokens) {
            mvc.perform(auth(get(PRODUCTS+"/test"),"Bearer "+token)).andExpect(status().isUnauthorized());
        }
        assertNull(LAST_TOKEN.get());
    }

    @Test void optimisticLockDoesNotSilentlyOverwrite() throws Exception {
        long c = category("Electronics");
        long id = product(c,seller,"Smart TV","TV-AA","LG","10");
        try (EntityManager first=emf.createEntityManager(); EntityManager second=emf.createEntityManager()) {
            first.getTransaction().begin();
            second.getTransaction().begin();
            Product a=first.find(Product.class,id);
            Product b=second.find(Product.class,id);
            a.changeStatus(ProductStatus.INACTIVE);
            first.getTransaction().commit();
            b.changeStatus(ProductStatus.DELETED);
            assertThrows(OptimisticLockException.class, second::flush);
            if (second.getTransaction().isActive()) second.getTransaction().rollback();
        }
        assertEquals(ProductStatus.INACTIVE,products.findById(id).orElseThrow().getStatus());
    }
}
