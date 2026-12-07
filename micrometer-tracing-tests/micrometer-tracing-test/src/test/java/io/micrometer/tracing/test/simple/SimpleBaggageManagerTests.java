/*
 * Copyright 2022 the original author or authors.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.micrometer.tracing.test.simple;

import io.micrometer.tracing.BaggageInScope;
import io.micrometer.tracing.Tracer;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.BDDAssertions.then;

class SimpleBaggageManagerTests {

    SimpleTracer tracer = new SimpleTracer();

    SimpleBaggageManager manager = new SimpleBaggageManager(tracer);

    @Test
    void should_create_baggage() {
        SimpleSpan simpleSpan = tracer.nextSpan();
        try (Tracer.SpanInScope scope = tracer.withSpan(simpleSpan.start())) {
            try (BaggageInScope baggage = manager.createBaggageInScope("foo", "bar")) {
                then(manager.getBaggage("foo").get()).isEqualTo("bar");
                then(manager.getBaggage(simpleSpan.context(), "foo").get()).isEqualTo("bar");
                then(manager.getAllBaggage()).containsEntry("foo", "bar");
            }
        }
        then(manager.getBaggage("foo").get()).isNull();
        then(manager.getAllBaggage()).isEmpty();
    }

    @Test
    void should_create_baggage_concurrently_for_shared_trace_context() throws Exception {
        SimpleSpan simpleSpan = tracer.nextSpan().start();
        CountDownLatch ready = new CountDownLatch(2);
        AtomicReference<@Nullable String> observed1 = new AtomicReference<>();
        AtomicReference<@Nullable String> observed2 = new AtomicReference<>();
        AtomicReference<@Nullable Throwable> error = new AtomicReference<>();

        Thread t1 = new Thread(() -> {
            try (Tracer.SpanInScope scope = tracer.withSpan(simpleSpan)) {
                ready.countDown();
                ready.await();
                try (BaggageInScope b = manager.createBaggageInScope("foo", "v1")) {
                    observed1.set(manager.getBaggage("foo").get());
                }
            }
            catch (Throwable t) {
                error.compareAndSet(null, t);
            }
        });
        Thread t2 = new Thread(() -> {
            try (Tracer.SpanInScope scope = tracer.withSpan(simpleSpan)) {
                ready.countDown();
                ready.await();
                try (BaggageInScope b = manager.createBaggageInScope("bar", "v2")) {
                    observed2.set(manager.getBaggage("bar").get());
                }
            }
            catch (Throwable t) {
                error.compareAndSet(null, t);
            }
        });

        t1.start();
        t2.start();
        t1.join();
        t2.join();
        simpleSpan.end();

        then(error.get()).isNull();
        then(observed1.get()).isEqualTo("v1");
        then(observed2.get()).isEqualTo("v2");
    }

}
