package com.dukaanai.backend;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import org.springframework.boot.test.context.SpringBootTest;

// Test properties take precedence over the running application's environment.
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@SpringBootTest(properties = {
        "spring.data.mongodb.uri=${TEST_MONGODB_URI:mongodb://localhost:27017/dukaansaathi_test?replicaSet=rs0}",
        "spring.data.mongodb.database=dukaansaathi_test"
})
public @interface MongoIntegrationTest {}
