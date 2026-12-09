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

import static io.gravitee.el.spel.context.SandboxFixtures.FIXTURES;
import static io.gravitee.el.spel.context.SecuredResolver.EL_WHITELIST_LIST_KEY;
import static io.gravitee.el.spel.context.SecuredResolver.EL_WHITELIST_MODE_KEY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;

import java.math.BigDecimal;
import java.nio.charset.Charset;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.Date;
import java.util.GregorianCalendar;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.assertj.core.api.InstanceOfAssertFactories;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayNameGeneration;
import org.junit.jupiter.api.DisplayNameGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.core.convert.TypeDescriptor;
import org.springframework.expression.TypeConverter;
import org.springframework.expression.spel.SpelEvaluationException;
import org.springframework.expression.spel.SpelMessage;
import org.springframework.expression.spel.standard.SpelExpressionParser;
import org.springframework.mock.env.MockEnvironment;

@DisplayNameGeneration(DisplayNameGenerator.ReplaceUnderscores.class)
class SecuredEvaluationContextTest {

    private static final SpelExpressionParser PARSER = new SpelExpressionParser();

    private final TypeConverter typeConverter = new SecuredEvaluationContext().getTypeConverter();

    @BeforeEach
    void init() {
        SecuredResolverTestInitializer.reinit(
            new MockEnvironment()
                .withProperty(EL_WHITELIST_MODE_KEY, "append")
                .withProperty(EL_WHITELIST_LIST_KEY + "[0]", SandboxFixtures.STATIC_MEMBERS_WHITELIST_ENTRY)
        );
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "T(" + FIXTURES + "StaticMembers).secret",
            "T(" + FIXTURES + "StaticMembers).values",
            "T(" + FIXTURES + "StaticMembers).holder",
            "T(" + FIXTURES + "StaticMembers).HOLDER",
            "T(" + FIXTURES + "StaticMembers).OBJECT",
            "T(" + FIXTURES + "StaticMembers).MAP",
            "T(" + FIXTURES + "StaticMembers).simpleName",
            "T(java.util.Collections).EMPTY_MAP",
            "T(String).CASE_INSENSITIVE_ORDER",
            "#fixture.secret",
            "#fixture.CONSTANT",
            "#fixture.class",
            "#fixture.plain",
            "{1,2,3}.iterator",
            "T(java.util.TimeZone).getTimeZone('UTC').toZoneId",
        }
    )
    void should_not_read_properties_outside_the_whitelist(String expression) {
        assertThat(catchThrowable(() -> evaluate(expression)))
            .as("evaluation error of %s", expression)
            .asInstanceOf(InstanceOfAssertFactories.type(SpelEvaluationException.class))
            .extracting(SpelEvaluationException::getMessageCode)
            .isEqualTo(SpelMessage.PROPERTY_OR_FIELD_NOT_READABLE);
    }

    @ParameterizedTest
    @ValueSource(
        strings = { "T(" + FIXTURES + "Unlisted)", "new " + FIXTURES + "Unlisted[2]", "#fixture instanceof T(" + FIXTURES + "Unlisted)" }
    )
    void should_not_resolve_types_outside_the_whitelist(String expression) {
        assertThat(evaluationError(expression)).as("evaluation error of %s", expression).isEqualTo(SpelMessage.TYPE_NOT_FOUND);
    }

    @Test
    void should_resolve_value_types_and_types_with_a_whitelisted_constructor_when_the_built_in_whitelist_is_replaced() {
        SecuredResolverTestInitializer.reinit(
            new MockEnvironment()
                .withProperty(EL_WHITELIST_MODE_KEY, "replace")
                .withProperty(EL_WHITELIST_LIST_KEY + "[0]", "new java.lang.IllegalStateException java.lang.String")
        );

        assertSoftly(softly -> {
            softly.assertThat(evaluate("T(String)")).as("String type").isEqualTo(String.class);
            softly.assertThat(evaluate("T(java.lang.Integer)")).as("boxed primitive type").isEqualTo(Integer.class);
            softly.assertThat(evaluate("(new String[]{'a'})[0]")).as("String array").isEqualTo("a");
            softly
                .assertThat(evaluate("(new java.lang.IllegalStateException[2]).length"))
                .as("array of a type with a whitelisted constructor")
                .isEqualTo(2);
            softly
                .assertThat(evaluationError("T(java.lang.Math)"))
                .as("type of the replaced built-in whitelist")
                .isEqualTo(SpelMessage.TYPE_NOT_FOUND);
        });
    }

    @Test
    void should_resolve_a_type_entry_without_allowing_its_members() {
        SecuredResolverTestInitializer.reinit(
            new MockEnvironment()
                .withProperty(EL_WHITELIST_MODE_KEY, "replace")
                .withProperty(EL_WHITELIST_LIST_KEY + "[0]", "type " + FIXTURES + "StaticMembers")
        );

        assertSoftly(softly -> {
            softly
                .assertThat(evaluate("T(" + FIXTURES + "StaticMembers)"))
                .as("referenced type")
                .isEqualTo(SandboxFixtures.StaticMembers.class);
            softly
                .assertThat(evaluationError("T(" + FIXTURES + "StaticMembers).allowed()"))
                .as("static method of a referenceable type")
                .isEqualTo(SpelMessage.METHOD_NOT_FOUND);
            softly
                // Not `allowed`: a property reader resolved by another test stays cached by the shared property accessor.
                .assertThat(evaluationError("T(" + FIXTURES + "StaticMembers).secret"))
                .as("static method of a referenceable type read as a property")
                .isEqualTo(SpelMessage.PROPERTY_OR_FIELD_NOT_READABLE);
        });
    }

    @Test
    void should_not_call_methods_of_built_in_referenceable_types() {
        assertSoftly(softly -> {
            softly.assertThat(evaluate("T(java.util.Locale).ROOT")).as("static field of a referenceable type").isEqualTo(Locale.ROOT);
            softly
                .assertThat(evaluationError("T(java.util.Locale).setDefault(T(java.util.Locale).ROOT)"))
                .as("static method of a referenceable type")
                .isEqualTo(SpelMessage.METHOD_NOT_FOUND);
            softly
                .assertThat(evaluationError("T(java.util.concurrent.TimeUnit).SECONDS.sleep(1)"))
                .as("instance method of a referenceable type")
                .isEqualTo(SpelMessage.METHOD_NOT_FOUND);
        });
    }

    @Test
    void should_keep_the_whitelist_available_while_it_is_re_initialized() throws InterruptedException {
        AtomicBoolean running = new AtomicBoolean(true);
        Thread reinitializer = new Thread(() -> {
            while (running.get()) {
                SecuredResolver.initialize(null);
            }
        });
        List<String> failures = new ArrayList<>();

        reinitializer.start();
        try {
            for (int i = 0; i < 5_000 && failures.isEmpty(); i++) {
                Throwable error = catchThrowable(() ->
                    evaluate("new String('x').length() + T(java.lang.Math).max(1, 2) + T(java.lang.Math).PI")
                );
                if (error != null) {
                    failures.add(error.getMessage());
                }
            }
        } finally {
            running.set(false);
            reinitializer.join();
        }

        assertThat(failures).as("evaluations failing while the whitelist is re-initialized").isEmpty();
    }

    @Test
    void should_refuse_a_non_whitelisted_method_of_a_resolvable_type() {
        SecuredResolverTestInitializer.reinit(
            new MockEnvironment()
                .withProperty(EL_WHITELIST_MODE_KEY, "replace")
                .withProperty(EL_WHITELIST_LIST_KEY + "[0]", SandboxFixtures.STATIC_MEMBERS_WHITELIST_ENTRY)
        );

        assertThat(evaluationError("T(" + FIXTURES + "StaticMembers).getSecret()")).isEqualTo(SpelMessage.METHOD_NOT_FOUND);
    }

    @Test
    void should_read_instance_properties_and_whitelisted_static_members() {
        assertSoftly(softly -> {
            softly.assertThat(evaluate("#fixture.name")).as("instance getter").isEqualTo("gravitee");
            softly.assertThat(evaluate("#record.name")).as("record accessor").isEqualTo("gravitee");
            softly.assertThat(evaluate("'abc'.length")).as("whitelisted instance method read by its name").isEqualTo(3);
            softly.assertThat(evaluate("T(java.lang.Math).PI")).as("static field of an allowed type").isEqualTo(Math.PI);
            softly.assertThat(evaluate("T(java.lang.System).currentTimeMillis")).as("whitelisted static method").isNotNull();
            softly.assertThat(evaluate("T(" + FIXTURES + "StaticMembers).allowed")).as("whitelisted fixture method").isEqualTo("allowed");
        });
    }

    @Test
    void should_not_convert_values_through_arbitrary_constructors_or_methods() {
        assertSoftly(softly -> {
            softly
                .assertThat(canConvert(String.class, SandboxFixtures.StringConstructed.class))
                .as("String to a type with a String constructor")
                .isFalse();
            softly
                .assertThat(canConvert(String.class, SandboxFixtures.FactoryBuilt.class))
                .as("String to a type with a valueOf factory")
                .isFalse();
            softly
                .assertThat(canConvert(SandboxFixtures.Convertible.class, SandboxFixtures.StringConstructed.class))
                .as("object with a toXxx() method to Xxx")
                .isFalse();
        });
    }

    @Test
    void should_keep_value_conversions() {
        assertSoftly(softly -> {
            softly.assertThat(canConvert(String.class, Integer.class)).as("String to Integer").isTrue();
            softly.assertThat(canConvert(String.class, int.class)).as("String to int").isTrue();
            softly.assertThat(canConvert(String.class, Boolean.class)).as("String to Boolean").isTrue();
            softly.assertThat(canConvert(String.class, BigDecimal.class)).as("String to BigDecimal").isTrue();
            softly.assertThat(canConvert(String.class, UUID.class)).as("String to UUID").isTrue();
            softly.assertThat(canConvert(String.class, Locale.class)).as("String to Locale").isTrue();
            softly.assertThat(canConvert(String.class, Charset.class)).as("String to Charset").isTrue();
            softly.assertThat(canConvert(String.class, ZoneId.class)).as("String to ZoneId").isTrue();
            softly.assertThat(canConvert(TimeZone.class, ZoneId.class)).as("TimeZone to ZoneId").isTrue();
            softly.assertThat(canConvert(ZonedDateTime.class, Instant.class)).as("ZonedDateTime to Instant").isTrue();
            softly.assertThat(canConvert(String.class, ZoneOffset.class)).as("String to ZoneOffset").isTrue();
            softly.assertThat(canConvert(GregorianCalendar.class, ZonedDateTime.class)).as("GregorianCalendar to ZonedDateTime").isTrue();
            softly.assertThat(canConvert(Date.class, Instant.class)).as("Date to Instant").isTrue();
            softly.assertThat(canConvert(Instant.class, Date.class)).as("Instant to Date").isTrue();
            softly.assertThat(canConvert(String.class, String[].class)).as("String to String[]").isTrue();
            softly.assertThat(canConvert(String.class, List.class)).as("String to List").isTrue();
            softly.assertThat(canConvert(Integer.class, String.class)).as("Integer to String").isTrue();
            softly.assertThat(canConvert(Map.class, String.class)).as("Map to String").isTrue();
            softly.assertThat(canConvert(Object.class, String.class)).as("Object to String").isTrue();
        });
    }

    @Test
    void should_convert_string_to_zone_id() {
        assertSoftly(softly ->
            softly
                .assertThat(
                    typeConverter.convertValue("Europe/Paris", TypeDescriptor.valueOf(String.class), TypeDescriptor.valueOf(ZoneId.class))
                )
                .as("converted zone")
                .isEqualTo(ZoneId.of("Europe/Paris"))
        );
    }

    @Test
    void should_convert_between_java_time_values() {
        ZonedDateTime zonedDateTime = ZonedDateTime.of(2026, 12, 9, 10, 30, 0, 0, ZoneId.of("Europe/Paris"));
        LocalDateTime localDateTime = zonedDateTime.toLocalDateTime();

        assertSoftly(softly -> {
            softly
                .assertThat(convert(zonedDateTime, LocalDate.class))
                .as("ZonedDateTime to LocalDate")
                .isEqualTo(LocalDate.of(2026, 12, 9));
            softly.assertThat(convert(zonedDateTime, LocalDateTime.class)).as("ZonedDateTime to LocalDateTime").isEqualTo(localDateTime);
            softly.assertThat(convert(zonedDateTime, LocalTime.class)).as("ZonedDateTime to LocalTime").isEqualTo(LocalTime.of(10, 30));
            softly
                .assertThat(convert(zonedDateTime, OffsetDateTime.class))
                .as("ZonedDateTime to OffsetDateTime")
                .isEqualTo(zonedDateTime.toOffsetDateTime());
            softly.assertThat(convert(zonedDateTime, Instant.class)).as("ZonedDateTime to Instant").isEqualTo(zonedDateTime.toInstant());
            softly
                .assertThat(convert(zonedDateTime.toOffsetDateTime(), LocalDate.class))
                .as("OffsetDateTime to LocalDate")
                .isEqualTo(LocalDate.of(2026, 12, 9));
            softly
                .assertThat(convert(localDateTime, LocalDate.class))
                .as("LocalDateTime to LocalDate")
                .isEqualTo(LocalDate.of(2026, 12, 9));
            softly.assertThat(convert(localDateTime, LocalTime.class)).as("LocalDateTime to LocalTime").isEqualTo(LocalTime.of(10, 30));
            softly.assertThat(convert("+02:00", ZoneOffset.class)).as("String to ZoneOffset").isEqualTo(ZoneOffset.ofHours(2));
            softly
                .assertThat(convert(GregorianCalendar.from(zonedDateTime), ZonedDateTime.class))
                .as("GregorianCalendar to ZonedDateTime")
                .isEqualTo(zonedDateTime);
            softly
                .assertThat(convert(Date.from(zonedDateTime.toInstant()), Instant.class))
                .as("Date to Instant")
                .isEqualTo(zonedDateTime.toInstant());
            softly
                .assertThat(convert(zonedDateTime.toInstant(), Date.class))
                .as("Instant to Date")
                .isEqualTo(Date.from(zonedDateTime.toInstant()));
        });
    }

    @Test
    void should_render_enums_through_their_name() {
        assertSoftly(softly -> {
            softly.assertThat(convert(ChronoUnit.DAYS, String.class)).as("enum overriding toString").isEqualTo("DAYS");
            softly.assertThat(convert(ChronoField.YEAR, String.class)).as("enum implementing an interface").isEqualTo("YEAR");
        });
    }

    private Object convert(Object value, Class<?> target) {
        return typeConverter.convertValue(value, TypeDescriptor.forObject(value), TypeDescriptor.valueOf(target));
    }

    private static SpelMessage evaluationError(String expression) {
        Throwable error = catchThrowable(() -> evaluate(expression));
        return error instanceof SpelEvaluationException spelError ? spelError.getMessageCode() : null;
    }

    private static Object evaluate(String expression) {
        SecuredEvaluationContext context = new SecuredEvaluationContext();
        context.setVariable("fixture", new Fixture());
        context.setVariable("record", new FixtureRecord("gravitee"));
        return PARSER.parseExpression(expression).getValue(context);
    }

    public static class Fixture {

        public static final String CONSTANT = "constant";

        public static String getSecret() {
            return "secret";
        }

        public String getName() {
            return "gravitee";
        }

        public String plain() {
            return "plain";
        }
    }

    public record FixtureRecord(String name) {}

    private boolean canConvert(Class<?> source, Class<?> target) {
        return typeConverter.canConvert(TypeDescriptor.valueOf(source), TypeDescriptor.valueOf(target));
    }
}
