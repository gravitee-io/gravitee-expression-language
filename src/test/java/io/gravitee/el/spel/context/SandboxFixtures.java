/*
 * Copyright © 2015 The Gravitee team (http://gravitee.io)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package io.gravitee.el.spel.context;

import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Types absent from the whitelist, used to check what expressions can reach.
 */
public final class SandboxFixtures {

    /** Prefix of the fixture type names in expressions. */
    public static final String FIXTURES = "io.gravitee.el.spel.context.SandboxFixtures$";

    private SandboxFixtures() {}

    /** Built through its public one-argument constructor. */
    public static class StringConstructed {

        public static final AtomicInteger INSTANCES = new AtomicInteger();

        // The String signature is what the test needs, not the value.
        @SuppressWarnings("java:S1172")
        public StringConstructed(String value) {
            INSTANCES.incrementAndGet();
        }
    }

    /** Built through its public static {@code valueOf} factory. */
    public static class FactoryBuilt {

        public static final AtomicInteger INSTANCES = new AtomicInteger();

        private FactoryBuilt() {
            INSTANCES.incrementAndGet();
        }

        // The String signature is what the test needs, not the value.
        @SuppressWarnings("java:S1172")
        public static FactoryBuilt valueOf(String value) {
            return new FactoryBuilt();
        }
    }

    /** Turned into a {@link StringConstructed} through its {@code toStringConstructed()} method. */
    public static class Convertible {

        public StringConstructed toStringConstructed() {
            return new StringConstructed("converted");
        }
    }

    /** Whitelist entry making {@link StaticMembers} resolvable while keeping its other members out of the whitelist. */
    public static final String STATIC_MEMBERS_WHITELIST_ENTRY = "method " + FIXTURES + "StaticMembers allowed";

    /** Static members read through the property syntax. */
    public static class StaticMembers {

        public static final Holder HOLDER = new Holder();

        // Typed as types that are referenceable only because the whitelist allows some of their methods.
        public static final Object OBJECT = new Holder();
        public static final Map<String, String> MAP = Map.of("key", "value");

        public static String getSecret() {
            return "secret";
        }

        public static Map<String, String> getValues() {
            return Map.of("key", "value");
        }

        public static Holder holder() {
            return HOLDER;
        }

        public static String allowed() {
            return "allowed";
        }
    }

    /** Type of a static field, absent from the whitelist. */
    public static class Holder {}

    /** Type declaring no whitelisted member. */
    public static class Unlisted {}
}
