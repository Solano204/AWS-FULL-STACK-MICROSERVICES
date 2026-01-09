package br.com.siecola.auditservice.products.repositories;

import br.com.siecola.auditservice.events.dto.ProductEventDto;
import br.com.siecola.auditservice.events.dto.ProductEventType;
import br.com.siecola.auditservice.events.dto.ProductFailureEventDto;
import br.com.siecola.auditservice.products.models.ProductEvent;
import br.com.siecola.auditservice.products.models.ProductFailureEvent;
import br.com.siecola.auditservice.products.models.ProductInfoEvent;
import br.com.siecola.auditservice.products.models.ProductInfoFailureEvent;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Repository;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbAsyncTable;
import software.amazon.awssdk.enhanced.dynamodb.DynamoDbEnhancedAsyncClient;
import software.amazon.awssdk.enhanced.dynamodb.TableSchema;

import java.time.Instant;
import java.util.concurrent.CompletableFuture;

@Repository
public class ProductFailureEventsRepository {
    private static final Logger LOG = LogManager.getLogger(ProductFailureEventsRepository.class);
    private final DynamoDbEnhancedAsyncClient dynamoDbEnhancedAsyncClient;
    private final DynamoDbAsyncTable<ProductFailureEvent> productFailureEventsTable;

    @Autowired
    public ProductFailureEventsRepository(@Value("${aws.events.ddb}") String eventsDdbName,
                                   DynamoDbEnhancedAsyncClient dynamoDbEnhancedAsyncClient) {
        this.dynamoDbEnhancedAsyncClient = dynamoDbEnhancedAsyncClient;
        this.productFailureEventsTable = dynamoDbEnhancedAsyncClient.table(eventsDdbName,
                TableSchema.fromBean(ProductFailureEvent.class));
    }

    public CompletableFuture<Void> create(ProductFailureEventDto productFailureEventDto,
                                          ProductEventType productEventType,
                                          String messageId, String requestId, String traceId) {
        long timestamp = Instant.now().toEpochMilli();
        long ttl = Instant.now().plusSeconds(300).getEpochSecond();

        ProductFailureEvent productFailureEvent = new ProductFailureEvent();
        productFailureEvent.setPk("#product_".concat(productEventType.name())); //#product_PRODUCT_FAILURE
        productFailureEvent.setSk(String.valueOf(timestamp));
        productFailureEvent.setCreatedAt(timestamp);
        productFailureEvent.setTtl(ttl);
        productFailureEvent.setEmail(productFailureEventDto.email());

        ProductInfoFailureEvent productInfoFailureEvent = new ProductInfoFailureEvent();
        productInfoFailureEvent.setId(productFailureEventDto.id());
        productInfoFailureEvent.setMessageId(messageId);
        productInfoFailureEvent.setRequestId(requestId);
        productInfoFailureEvent.setTraceId(traceId);
        productInfoFailureEvent.setError(productFailureEventDto.error());
        productInfoFailureEvent.setStatus(productFailureEventDto.status());

        productFailureEvent.setInfo(productInfoFailureEvent);
        return productFailureEventsTable.putItem(productFailureEvent);
    }


}










