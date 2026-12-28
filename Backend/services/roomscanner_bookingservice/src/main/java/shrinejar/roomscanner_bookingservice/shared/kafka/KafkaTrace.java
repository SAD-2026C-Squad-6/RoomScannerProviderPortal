package shrinejar.roomscanner_bookingservice.shared.kafka;

import java.nio.charset.StandardCharsets;

import org.apache.kafka.clients.consumer.ConsumerRecord;
import org.apache.kafka.clients.producer.ProducerRecord;
import org.apache.kafka.clients.producer.RecordMetadata;
import org.apache.kafka.common.header.Header;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.listener.RecordInterceptor;
import org.springframework.kafka.support.ProducerListener;

/**
 * One "traffic" log line per Kafka message this service sends or receives: topic, key and partition, never the
 * content. Spring Boot gives these to its KafkaTemplate and to every @KafkaListener.
 */
@Configuration
class KafkaTrace {

    private static final Logger log = LoggerFactory.getLogger("traffic");

    @Bean
    ProducerListener<Object, Object> kafkaProducerListener() {
        return new ProducerListener<>() {
            @Override
            public void onSuccess(ProducerRecord<Object, Object> record, RecordMetadata sent) {
                log.info("Kafka out {} key={} partition={}", record.topic(), record.key(), sent.partition());
            }

            @Override
            public void onError(ProducerRecord<Object, Object> record, RecordMetadata sent, Exception ex) {
                log.warn("Kafka out FAILED {} key={}: {}", record.topic(), record.key(), ex.toString());
            }
        };
    }

    @Bean
    RecordInterceptor<Object, Object> kafkaRecordInterceptor() {
        return (record, consumer) -> {
            log.info("Kafka in {} key={} partition={}{}", record.topic(), record.key(), record.partition(), source(record));
            return record;
        };
    }

    // A message on a shard's topic says where it first came from
    static String source(ConsumerRecord<?, ?> record) {
        Header header = record.headers().lastHeader(ShardForwarder.SOURCE_HEADER);
        return header == null ? "" : " (from " + new String(header.value(), StandardCharsets.UTF_8) + ")";
    }
}
