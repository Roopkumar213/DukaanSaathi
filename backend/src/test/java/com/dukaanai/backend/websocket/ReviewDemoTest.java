package com.dukaanai.backend.websocket;

import com.dukaanai.backend.dto.ProductDtos.ProductRequest;
import com.dukaanai.backend.entity.Shop;
import com.dukaanai.backend.entity.User;
import com.dukaanai.backend.repository.SaleRepository;
import com.dukaanai.backend.repository.ShopRepository;
import com.dukaanai.backend.repository.UserRepository;
import com.dukaanai.backend.security.JwtTokenProvider;
import com.dukaanai.backend.security.UserPrincipal;
import com.dukaanai.backend.service.impl.SarvamAIService;
import com.dukaanai.backend.service.InventoryService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.math.BigDecimal;
import java.net.URI;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import com.dukaanai.backend.dto.SaleDtos.*;
import com.dukaanai.backend.service.SaleService;
import com.dukaanai.backend.repository.ProductRepository;
import java.net.http.*;
import java.util.concurrent.*;
import java.util.UUID;

@org.springframework.boot.test.context.SpringBootTest(
    webEnvironment=org.springframework.boot.test.context.SpringBootTest.WebEnvironment.RANDOM_PORT,
    properties={"server.address=127.0.0.1",
        "spring.data.mongodb.uri=${TEST_MONGODB_URI:mongodb://localhost:27017/dukaansaathi_test?replicaSet=rs0}",
        "spring.data.mongodb.database=dukaansaathi_test"})
class ReviewDemoTest {
    @org.springframework.boot.test.web.server.LocalServerPort int port;
    @org.springframework.boot.test.mock.mockito.MockBean SarvamAIService sarvam;
    @Autowired UserRepository userRepository;
    @Autowired ShopRepository shopRepository;
    @Autowired InventoryService inventoryService;
    @Autowired ProductRepository products;
    @Autowired SaleRepository sales;
    @Autowired SaleService service;
    @Autowired com.dukaanai.backend.service.VoiceBusinessTools business;
    @Autowired JwtTokenProvider jwtTokenProvider;
    @Autowired ObjectMapper objectMapper;
    User owner;
    Shop shop;

    @BeforeEach void fixture() {
        owner = userRepository.save(User.builder()
                .email("ws-owner-" + System.nanoTime() + "@dukaansaathi.test")
                .password("hashed")
                .fullName("Lakshmi Rao")
                .build());

        shop = shopRepository.save(Shop.builder()
                .name("Lakshmi Kirana")
                .ownerId(owner.getId())
                .build());

        inventoryService.createProduct(shop.getId(), ProductRequest.builder().name("Rice").unit("kg")
            .category("Food").quantity(BigDecimal.valueOf(99)).price(BigDecimal.valueOf(50)).build());
        inventoryService.createProduct(shop.getId(), ProductRequest.builder().name("Sugar").unit("kg")
            .category("Food").quantity(BigDecimal.TEN).price(BigDecimal.valueOf(100)).build());
    }

    private final BlockingQueue<String> events=new LinkedBlockingQueue<>();
    private WebSocket socket;
    private JsonNode exchange(int turn,String input) throws Exception {
        String type=turn<6?"text_query":"confirm_sale";
        socket.sendText(objectMapper.createObjectNode().put("type",type).put("turn",turn)
                .put(turn<6?"text":"draftId",input).put("language","en").toString(),true).join();
        for(int n=0;n<15;n++) {
            String frame=events.poll(10,TimeUnit.SECONDS);
            assertNotNull(frame,"missing reply on turn "+turn);
            var e=objectMapper.readTree(frame);
            if(java.util.Set.of("session_ready","state","reply_preview","transcript").contains(e.path("type").asText())) continue;
            assertEquals(turn,e.path("turn").asInt());
            System.out.println("REVIEW "+turn+" "+(turn<6?input:type)+" => "+e.path("type").asText()+" "+e.path("spokenReply").asText()+" "+e.path("message").asText());
            return e;
        }
        throw new AssertionError("too many events");
    }
    @Test void demo() throws Exception {
        String jsonLines="""
            {"op":"quote","items":[{"name":"Rice","qty":2,"unit":"kg"}]}
            {"op":"quote","items":[{"name":"@last","qty":2,"unit":"kg"}]}
            {"op":"capacity","items":[{"name":"Sugar","qty":12,"unit":"kg"}]}
            {"op":"sale","customer":"Meena","items":[{"name":"Rice","qty":5,"unit":"kg"}]}
            {"op":"payment","method":"CASH","amount":150,"due":100}
            """;
        var queue = new java.util.ArrayDeque<>(jsonLines.strip().lines().toList());
        doAnswer(a -> {
            var response = objectMapper.createObjectNode().put("finish_reason","stop");
            response.putObject("message").put("content",queue.removeFirst());
            return response;
        }).when(sarvam).streamShop(any(),any(),any());
        String jwt=jwtTokenProvider.generateToken(UserPrincipal.create(owner,shop));
        socket=HttpClient.newHttpClient().newWebSocketBuilder().buildAsync(
            URI.create("ws://127.0.0.1:"+port+"/ws/voice-assistant?token="+jwt),new WebSocket.Listener(){
                final StringBuilder buffer=new StringBuilder();
                public CompletionStage<?> onText(WebSocket ws,CharSequence part,boolean last) {
                    buffer.append(part);
                    if(last){ events.add(buffer.toString()); buffer.setLength(0); }
                    ws.request(1);
                    return null;
                }
            }).join();
        try {
            assertTrue(exchange(1,"Price of 2 kg rice?").path("spokenReply").asText().contains("₹100"));
            assertTrue(exchange(2,"And what about 3 kg?").path("spokenReply").asText().contains("₹150"));
            assertTrue(exchange(3,"Enough for 12 kg sugar?").path("spokenReply").asText().contains("2 kg short"));
            var bill=exchange(4,"Draft 5 kg rice for Meena. Don't save.").path("data");
            assertEquals(250,bill.path("totalAmount").asInt());
            var tender=exchange(5,"Rs 150 cash and Rs 100 due").path("data");
            assertEquals(100,tender.path("due").asInt());
            assertTrue(sales.findByShopIdOrderByCreatedAtDesc(shop.getId()).isEmpty());
            String id=bill.path("draftId").asText();
            assertEquals("sale_finalized",exchange(6,id).path("type").asText());
            assertEquals("error",exchange(7,id).path("type").asText());
            var saved=sales.findByShopIdOrderByCreatedAtDesc(shop.getId());
            assertEquals(1,saved.size());
            assertEquals(150,saved.getFirst().getReceivedAmount().intValueExact());
            assertEquals(94,products.findByShopIdAndNameIgnoreCase(shop.getId(),"Rice").orElseThrow().getQuantity().intValueExact());
        } finally { socket.abort(); }
    }

    @Test void stockReplayAndShopScope() {
        var draft=business.prepareStock(shop.getId(),"Sugar","kg",BigDecimal.ONE,BigDecimal.valueOf(100));
        assertThrows(IllegalArgumentException.class,()->business.addStock("foreign",draft));
        business.addStock(shop.getId(),draft);
        assertThrows(org.springframework.dao.DuplicateKeyException.class,()->business.addStock(shop.getId(),draft));
        assertEquals(11,products.findByShopIdAndNameIgnoreCase(shop.getId(),"Sugar").orElseThrow().getQuantity().intValueExact());
    }

    @Test void lastStockRace() throws Exception {
        var sugar=products.findByShopIdAndNameIgnoreCase(shop.getId(),"Sugar").orElseThrow();
        var start=new CyclicBarrier(2);
        Callable<CreateSaleRequest> buy=()->{
            var request=CreateSaleRequest.builder().draftId(UUID.randomUUID()).customerName("Buyer"+Thread.currentThread().threadId())
                .items(List.of(SaleItemRequest.builder().productId(sugar.getId()).productName("Sugar").unit("kg")
                    .quantity(BigDecimal.TEN).unitPrice(sugar.getPrice()).build()))
                .receivedAmount(BigDecimal.valueOf(1000)).paymentMode("CASH").build();
            start.await(5,TimeUnit.SECONDS);
            try { service.createSale(shop.getId(),request); return request; }
            catch(RuntimeException conflict) {
                Throwable cause=conflict;
                while(cause.getCause()!=null && !(cause instanceof com.mongodb.MongoException)) cause=cause.getCause();
                if (!(cause instanceof com.mongodb.MongoException mongo && mongo.getCode()==112)
                        && !(conflict instanceof IllegalArgumentException && conflict.getMessage().startsWith("Insufficient inventory")))
                    throw conflict;
                System.out.println("Race rejection "+conflict.getClass().getSimpleName());
                return null;
            }
        };
        try(var pool=Executors.newFixedThreadPool(2)){
            var a=pool.submit(buy); var b=pool.submit(buy);
            var first=a.get(); var second=b.get();
            assertTrue((first==null)^(second==null));
            service.createSale(shop.getId(),first==null?second:first);
            assertEquals(1,sales.findByShopIdOrderByCreatedAtDesc(shop.getId()).size());
            assertEquals(0,products.findById(sugar.getId()).orElseThrow().getQuantity().signum());
        }
    }
}
