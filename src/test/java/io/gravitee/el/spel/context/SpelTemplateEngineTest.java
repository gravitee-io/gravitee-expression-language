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
import static io.gravitee.el.spel.context.SecuredMethodResolver.EL_WHITELIST_LIST_KEY;
import static io.gravitee.el.spel.context.SecuredMethodResolver.EL_WHITELIST_MODE_KEY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.assertj.core.api.SoftAssertions.assertSoftly;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import io.gravitee.common.http.HttpMethod;
import io.gravitee.common.http.HttpVersion;
import io.gravitee.common.util.LinkedMultiValueMap;
import io.gravitee.common.util.MultiValueMap;
import io.gravitee.el.TemplateContext;
import io.gravitee.el.TemplateEngine;
import io.gravitee.el.exceptions.ExpressionEvaluationException;
import io.gravitee.el.spel.EvaluableRequest;
import io.gravitee.el.spel.Request;
import io.gravitee.el.spel.TestDeferredFunctionHolder;
import io.gravitee.gateway.api.Response;
import io.gravitee.gateway.api.context.SimpleExecutionContext;
import io.gravitee.gateway.api.http.HttpHeaders;
import io.gravitee.gateway.api.proxy.ProxyResponse;
import io.gravitee.gateway.reactive.api.context.http.HttpRequest;
import io.gravitee.gateway.reactive.api.context.http.HttpResponse;
import io.reactivex.rxjava3.core.Maybe;
import io.reactivex.rxjava3.observers.TestObserver;
import io.vertx.core.Vertx;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import lombok.AllArgsConstructor;
import lombok.SneakyThrows;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayNameGeneration;
import org.junit.jupiter.api.DisplayNameGenerator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.Mockito;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.ConfigurableEnvironment;
import org.springframework.core.env.Environment;
import org.springframework.expression.ParseException;
import org.springframework.mock.env.MockEnvironment;

/**
 * @author David BRASSELY (david.brassely at graviteesource.com)
 * @author GraviteeSource Team
 */
@ExtendWith(MockitoExtension.class)
@DisplayNameGeneration(DisplayNameGenerator.ReplaceUnderscores.class)
class SpelTemplateEngineTest {

    @Mock
    protected Request request;

    @BeforeEach
    void init() {
        ConfigurableEnvironment environment = new MockEnvironment()
            .withProperty(EL_WHITELIST_MODE_KEY, "append")
            .withProperty(EL_WHITELIST_LIST_KEY + "[0]", "class io.gravitee.el.spel.TestDeferredFunctionHolder");
        reinitSecuredResolver(environment);
    }

    @ParameterizedTest
    @CsvSource(
        quoteCharacter = '"',
        value = {
            "{#request.headers['X-Gravitee-Endpoint']}, my_api_host",
            "{#request.headers['X-Gravitee-Endpoint']+'-custom'}, my_api_host-custom",
            "custom-{#request.headers['X-Gravitee-Endpoint']}, custom-my_api_host",
        }
    )
    void should_transform_with_request_header(String given, String expected) {
        final HttpHeaders headers = HttpHeaders.create().add("X-Gravitee-Endpoint", "my_api_host");

        when(request.headers()).thenReturn(headers);

        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        assertThat(engine.evalNow(given, String.class)).isEqualTo(expected);
    }

    @Test
    void should_transform_with_request_header_empty_header_list() {
        HttpHeaders headers = HttpHeaders.create();

        when(request.headers()).thenReturn(headers);

        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        final TestObserver<Boolean> obs = engine.eval("{#request.headers['X-Gravitee-Endpoint'] == null}", Boolean.class).test();
        obs.assertResult(true);
    }

    @Test
    void should_transform_with_request_header_multiple_values() {
        final HttpHeaders headers = HttpHeaders
            .create()
            .add("X-Gravitee-Endpoint", "my_api_host")
            .add("X-Gravitee-Endpoint", "my_api_host2");

        when(request.headers()).thenReturn(headers);

        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        final TestObserver<String> obs = engine.eval("{#request.headers['X-Gravitee-Endpoint']}", String.class).test();
        obs.assertResult("my_api_host,my_api_host2");
    }

    @Test
    void should_transform_with_request_header_multiple_values_with_index() {
        final HttpHeaders headers = HttpHeaders
            .create()
            .add("X-Gravitee-Endpoint", "my_api_host")
            .add("X-Gravitee-Endpoint", "my_api_host2");

        when(request.headers()).thenReturn(headers);

        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        final TestObserver<String> obs = engine.eval("{#request.headers['X-Gravitee-Endpoint'][0]}", String.class).test();
        obs.assertResult("my_api_host");
    }

    @Test
    void should_transform_with_request_header_with_spaces() {
        final HttpHeaders headers = HttpHeaders.create().add("X-Gravitee-Endpoint", "my_api_host");

        when(request.headers()).thenReturn(headers);

        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        final TestObserver<String> obs = engine.eval("{ #request.headers['X-Gravitee-Endpoint'] }", String.class).test();
        obs.assertResult("my_api_host");
    }

    @Test
    void should_transform_with_request_header_getValue() {
        final HttpHeaders headers = HttpHeaders.create().add("X-Gravitee-Endpoint", "my_api_host");
        final EvaluableRequest evaluableRequest = new EvaluableRequest(this.request);

        when(request.headers()).thenReturn(headers);

        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", evaluableRequest);

        final TestObserver<EvaluableRequest> requestObs = engine.eval("{#request}", EvaluableRequest.class).test();
        requestObs.assertResult(evaluableRequest);

        final TestObserver<HttpHeaders> headersObs = engine.eval("{#request.headers}", HttpHeaders.class).test();
        headersObs.assertResult(headers);
    }

    @Test
    void should_transform_with_request_query_parameter() {
        final MultiValueMap<String, String> parameters = new LinkedMultiValueMap<>();
        parameters.put("param", Collections.singletonList("myparam"));

        when(request.parameters()).thenReturn(parameters);

        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        final TestObserver<String> obs = engine.eval("{#request.params['param']}", String.class).test();
        obs.assertResult("myparam");
    }

    @Test
    void should_transform_with_request_query_parameter_getValue() {
        final MultiValueMap<String, String> parameters = new LinkedMultiValueMap<>();
        final EvaluableRequest evaluableRequest = new EvaluableRequest(this.request);

        parameters.put("param", Collections.singletonList("myparam"));

        when(request.parameters()).thenReturn(parameters);

        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", evaluableRequest);

        final TestObserver<EvaluableRequest> requestObs = engine.eval("{#request}", EvaluableRequest.class).test();
        requestObs.assertResult(evaluableRequest);

        final TestObserver<MultiValueMap> headersObs = engine.eval("{#request.params}", MultiValueMap.class).test();
        headersObs.assertResult(parameters);
    }

    @Test
    void should_transform_with_request_query_parameter_multiple_values() {
        final MultiValueMap<String, String> parameters = new LinkedMultiValueMap<>();
        parameters.put("param", Arrays.asList("myparam", "myparam2"));

        when(request.parameters()).thenReturn(parameters);

        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        final TestObserver<String> obs = engine.eval("{#request.params['param'][1]}", String.class).test();
        obs.assertResult("myparam2");
    }

    @Test
    void should_transform_with_properties() {
        when(request.path()).thenReturn("/stores/123");

        final Map<String, Object> properties = new HashMap<>();
        properties.put("name_123", "Doe");
        properties.put("firstname_123", "John");

        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));
        engine.getTemplateContext().setVariable("properties", properties);

        final TestObserver<String> obs = engine
            .eval(
                "<user><id>{#request.paths[2]}</id><name>{#properties['name_123']}</name><firstname>{#properties['firstname_' + #request.paths[2]]}</firstname></user>",
                String.class
            )
            .test();
        obs.assertResult("<user><id>123</id><name>Doe</name><firstname>John</firstname></user>");
    }

    @Test
    void should_transform_json_content() {
        when(request.path()).thenReturn("/stores/123");

        final Map<String, Object> properties = new HashMap<>();
        properties.put("name_123", "Doe");
        properties.put("firstname_123", "John");

        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));
        engine.getTemplateContext().setVariable("properties", properties);

        final TestObserver<String> obs = engine
            .eval(
                "[{id: {#request.paths[2]}, firstname: {#properties['firstname_123']}, name: {#properties['name_123']}, age: 0}]",
                String.class
            )
            .test();
        obs.assertResult("[{id: 123, firstname: John, name: Doe, age: 0}]");
    }

    @Test
    void should_call_random_function() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<String> obs = engine.eval("age: {(T(java.lang.Math).random() * 60).intValue()}", String.class).test();
        obs.assertValue(v -> v.matches("age: \\d+"));
        obs.assertComplete();
    }

    @Test
    void should_xpath_function() {
        EvaluableRequest req = Mockito.mock(EvaluableRequest.class);
        when(req.getContent())
            .thenReturn(
                "<?xml version=\"1.0\" encoding=\"UTF-8\"?>" +
                "<root>" +
                "<lastname>DOE</lastname>" +
                "<firstname>JOHN</firstname>" +
                "<age>35</age>" +
                "</root>"
            );

        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", req);

        String content = "{#xpath(#request.content, './/lastname')}";
        TestObserver<String> obs = engine.eval(content, String.class).test();
        obs.assertResult("DOE");

        content = "{#xpath(#request.content, './/age', 'number') + 20}";
        obs = engine.eval(content, String.class).test();
        obs.assertResult("55.0");

        content = "{#xpath(#request.content, './/something')}";
        obs = engine.eval(content, String.class).test();
        obs.assertResult("");
    }

    @Test
    void should_json_path_function() {
        EvaluableRequest req = Mockito.mock(EvaluableRequest.class);
        when(req.getContent()).thenReturn("{ \"lastname\": \"DOE\", \"firstname\": \"JOHN\", \"age\": 35 }");

        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", req);

        String content = "{#jsonPath(#request.content, '$.lastname')}";
        TestObserver<String> obs = engine.eval(content, String.class).test();
        obs.assertResult("DOE");

        content = "{#jsonPath(#request.content, '$.age') + 20}";
        obs = engine.eval(content, String.class).test();
        obs.assertResult("55");

        content = "{#jsonPath(#request.content, '$.something')}";
        obs = engine.eval(content, String.class).test();
        obs.assertResult();
    }

    @Test
    @SneakyThrows
    void should_avoid_calling_eval_blocking_on_eventloop() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("name", "gravitee");

        String content = "Hello {#name}";

        CountDownLatch latch = new CountDownLatch(1);
        Vertx
            .vertx()
            .runOnContext(v -> {
                assertThrows(ExpressionEvaluationException.class, () -> engine.evalBlocking(content, String.class));
                latch.countDown();
            });

        assertThat(latch.await(10, TimeUnit.SECONDS)).isEqualTo(true);
    }

    @Test
    @SneakyThrows
    void should_call_eval_blocking_when_not_on_eventloop() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("name", "gravitee");

        String content = "Hello {#name}";

        assertThat(engine.evalBlocking(content, String.class)).isEqualTo("Hello gravitee");
    }

    @Test
    void should_call_literal() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("name", "gravitee");

        String content = "Hello {#name}";

        engine.eval(content, String.class).test().assertResult("Hello gravitee");
    }

    @Test
    void should_evaluate_deferred_functions() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setDeferredFunctionHolderVariable("custom", new TestDeferredFunctionHolder());

        String content = "{#custom.get('val1', 'val2')}";

        engine.eval(content, String.class).test().assertResult("resolved('val1', 'val2')");
    }

    @Test
    void should_evaluate_deferred_functions_several_times() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setDeferredFunctionHolderVariable("custom", new TestDeferredFunctionHolder());

        String content = "{#custom.get('val1', 'val2')}";

        for (int i = 0; i < 10; i++) {
            engine.eval(content, String.class).test().assertResult("resolved('val1', 'val2')");
        }
    }

    @Test
    void should_evaluate_deferred_functions_with_delay() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setDeferredFunctionHolderVariable("custom", new TestDeferredFunctionHolder(200));

        String content = "{#custom.get('val1', 'val2')}";

        engine.eval(content, String.class).test().awaitDone(1, TimeUnit.SECONDS).assertResult("resolved('val1', 'val2')");
    }

    @Test
    void should_evaluate_deferred_functions_with_list_index() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setDeferredFunctionHolderVariable("custom", new TestDeferredFunctionHolder());

        String content = "{#custom.getList('val1', 'val2')[0]}";

        engine.eval(content, String.class).test().assertResult("resolved('val1')");
    }

    @Test
    void should_evaluate_deferred_functions_with_list_and_el_as_index() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setDeferredFunctionHolderVariable("custom", new TestDeferredFunctionHolder());
        engine.getTemplateContext().setVariable("index", 0);

        String content = "{#custom.getList('val1', 'val2')[#index]}";

        engine.eval(content, String.class).test().assertResult("resolved('val1')");
    }

    @Test
    void should_evaluate_deferred_functions_with_list_and_deferred_as_index() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setDeferredFunctionHolderVariable("custom", new TestDeferredFunctionHolder());

        String content = "{#custom.getList('val1', 'val2')[#custom.getIndex(0)]}";

        engine.eval(content, String.class).test().assertResult("resolved('val1')");
    }

    @Test
    void should_evaluate_list_with_deferred_as_index() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setDeferredFunctionHolderVariable("custom", new TestDeferredFunctionHolder());

        engine.getTemplateContext().setVariable("something", "resolved");

        String content = "{#something.split(',')[#custom.getIndex(0)]}";

        engine.eval(content, String.class).test().assertResult("resolved");
    }

    @Test
    void should_evaluate_deferred_functions_with_el() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setDeferredFunctionHolderVariable("custom", new TestDeferredFunctionHolder());
        engine.getTemplateContext().setVariable("properties", Map.of("prop1", "val1", "prop2", "val2"));

        String content = "{#custom.get(#properties['prop1'], #properties['prop2'])}";

        engine.eval(content, String.class).test().assertResult("resolved('val1', 'val2')");
    }

    @Test
    void should_evaluate_deferred_functions_in_a_literal() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setDeferredFunctionHolderVariable("custom", new TestDeferredFunctionHolder());

        String content = "Hello {#custom.get('val1', 'val2')}";

        engine.eval(content, String.class).test().assertResult("Hello resolved('val1', 'val2')");
    }

    @Test
    void should_evaluate_deferred_functions_in_a_literal_with_multi_el() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setDeferredFunctionHolderVariable("custom", new TestDeferredFunctionHolder());

        String content = "{#custom.get('val1','val2')} is not equals to {#custom.get('val3', 'val4')}";

        engine.eval(content, String.class).test().assertResult("resolved('val1', 'val2') is not equals to resolved('val3', 'val4')");
    }

    @Test
    void should_evaluate_deferred_functions_and_contains() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setDeferredFunctionHolderVariable("custom", new TestDeferredFunctionHolder());

        String content = "{#custom.get('val1', 'v2').contains('resolved')}";

        engine.eval(content, Boolean.class).test().assertResult(true);
    }

    @Test
    void should_evaluate_deferred_functions_with_contains_and_deferred_functions_argument() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setDeferredFunctionHolderVariable("custom", new TestDeferredFunctionHolder());

        String content = "{#custom.get('val1', 'val2').contains(#custom.get('val3', 'val4'))}";

        engine.eval(content, Boolean.class).test().assertResult(false);
    }

    @Test
    void should_evaluate_string_contains() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setDeferredFunctionHolderVariable("custom", new TestDeferredFunctionHolder());

        String content = "{('Hello'.contains('Hello'))}";

        engine.eval(content, Boolean.class).test().assertResult(true);
    }

    @Test
    void should_evaluate_string_contains_with_deferred_functions() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setDeferredFunctionHolderVariable("custom", new TestDeferredFunctionHolder());

        String content = "{('Hello'.contains(#custom.get('val1', 'val2')))}";

        engine.eval(content, String.class).test().assertResult("false");
    }

    @Test
    void should_evaluate_deferred_functions_with_complex_el() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setDeferredFunctionHolderVariable("custom", new TestDeferredFunctionHolder());
        engine
            .getTemplateContext()
            .setVariable(
                "properties",
                Map.of(
                    "prop1",
                    "val1",
                    "prop2",
                    "val2",
                    "prop3",
                    "val3",
                    "prop4",
                    "val4",
                    "prop5",
                    "val5",
                    "prop6",
                    "val6",
                    "prop7",
                    "val7",
                    "prop8",
                    "val8"
                )
            );

        String content =
            "{#custom.get(#custom.get(#properties['prop1'], #properties['prop2']), #custom.get(#properties['prop3'], #properties['prop4'])).concat(' ').concat(#custom.get(#custom.get(#properties['prop5'], #properties['prop6']), #custom.get(#properties['prop7'], #properties['prop8'])))}";

        engine
            .eval(content, String.class)
            .test()
            .assertResult(
                "resolved('resolved('val1', 'val2')', 'resolved('val3', 'val4')') resolved('resolved('val5', 'val6')', 'resolved('val7', 'val8')')"
            );
    }

    @Test
    void should_evaluate_deferred_functions_with_type() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setDeferredFunctionHolderVariable("custom", new TestDeferredFunctionHolder());

        String content = "{ T(java.util.Base64).getEncoder().encodeToString(#custom.get('val1', 'val2').getBytes()) }";

        engine.eval(content, String.class).test().assertResult("cmVzb2x2ZWQoJ3ZhbDEnLCAndmFsMicp");
    }

    @Test
    void should_evaluate_deferred_function_returning_single() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setDeferredFunctionHolderVariable("custom", new TestDeferredFunctionHolder());

        String content = "{#custom.getIndex(0)}";

        engine.eval(content, Integer.class).test().assertResult(0);
    }

    @Test
    void should_check_request_content_function() {
        EvaluableRequest req = Mockito.mock(EvaluableRequest.class);
        when(req.getContent()).thenReturn("pong\n");

        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", req);

        final TestObserver<Boolean> obs = engine.eval("{#request.content.startsWith('pong')}", Boolean.class).test();
        obs.assertResult(true);
    }

    @Test
    void should_json_path_function_for_boolean() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("profile", "{ \"lastname\": \"DOE\", \"firstname\": \"JOHN\", \"age\": 35 }");

        String content = "{#jsonPath(#profile, '$.identity_provider_id') == 'idp_6'}";
        TestObserver<Boolean> obs = engine.eval(content, Boolean.class).test();
        obs.assertResult(false);

        content = "{#jsonPath(#profile, '$.lastname') == 'DOE'}";
        obs = engine.eval(content, Boolean.class).test();
        obs.assertResult(true);

        content = "{#jsonPath(#profile, '$.lastname') == 'DONE'}";
        obs = engine.eval(content, Boolean.class).test();
        obs.assertResult(false);
    }

    @Test
    void should_json_path_function_groups_for_boolean() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine
            .getTemplateContext()
            .setVariable(
                "profile",
                "{ \"lastname\": \"DOE\", \"firstname\": \"JOHN\", \"age\": 35" +
                ", \"groups\" : [\"Group1\", \"Group2\", \"Group3\"]" +
                ", \"emptiness\" : []" +
                ", \"nothingness\" : null" +
                " }"
            );

        String content = "{#jsonPath(#profile, '$.groups').contains('Group2')}";
        TestObserver<Boolean> obs = engine.eval(content, Boolean.class).test();
        obs.assertResult(true);

        content = "{#jsonPath(#profile, '$.groups').contains('Group4')}";
        obs = engine.eval(content, Boolean.class).test();
        obs.assertResult(false);

        content = "{#jsonPath(#profile, '$.emptiness').contains('Group4')}";
        obs = engine.eval(content, Boolean.class).test();
        obs.assertResult(false);

        content = "{#jsonPath(#profile, '$.nothingness')?.contains('Group4')?:false}";
        obs = engine.eval(content, Boolean.class).test();
        obs.assertResult(false);
    }

    @Test
    void should_not_allowed_class_method() {
        String expression = "{T(java.lang.Class).forName('java.lang.Math')}";
        final TemplateEngine engine = TemplateEngine.templateEngine();

        final TestObserver<Object> obs = engine.eval(expression, Object.class).test();
        obs.assertError(ExpressionEvaluationException.class);
    }

    @Test
    void should_allow_math_method() {
        String expression = "{T(java.lang.Math).abs(60)}";
        final TemplateEngine engine = TemplateEngine.templateEngine();

        final TestObserver<Integer> obs = engine.eval(expression, Integer.class).test();
        obs.assertResult(60);
    }

    @Test
    void should_not_allow_add_param() {
        when(request.parameters()).thenReturn(new LinkedMultiValueMap<>());

        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        final TestObserver<Object> obs = engine.eval("{#request.params.add('test', 'test')}", Object.class).test();
        obs.assertError(ExpressionEvaluationException.class);
    }

    @Test
    void should_not_allow_remove_param() {
        when(request.parameters()).thenReturn(new LinkedMultiValueMap<>());

        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        final TestObserver<Object> obs = engine.eval("{#request.params.remove('test')}", Object.class).test();
        obs.assertError(ExpressionEvaluationException.class);
    }

    @Test
    void should_not_allow_to_add_header() {
        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        final TestObserver<Object> obs = engine.eval("{#request.headers.add('X-Gravitee-Endpoint', 'test')}", Object.class).test();
        obs.assertError(ExpressionEvaluationException.class);
    }

    @Test
    void should_not_allow_to_remove_header() {
        when(request.headers()).thenReturn(HttpHeaders.create());

        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        final TestObserver<Object> obs = engine.eval("{#request.headers.remove('X-Gravitee-Endpoint')}", Object.class).test();
        obs.assertError(ExpressionEvaluationException.class);
    }

    @Test
    void should_allow_method_from_super_type() {
        ArrayList<String> list = new ArrayList<>();
        list.add("test");

        LinkedList<String> linkedList = new LinkedList<>();
        linkedList.add("test");

        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("list", list);
        engine.getTemplateContext().setVariable("linkedList", linkedList);

        final TestObserver<Boolean> obs = engine.eval("{# list.contains('test') and #linkedList.contains('test')}", Boolean.class).test();
        obs.assertResult(true);
    }

    @Test
    void should_allow_method_from_configuration() {
        ConfigurableEnvironment environment = new MockEnvironment()
            .withProperty(EL_WHITELIST_MODE_KEY, "append")
            .withProperty(EL_WHITELIST_LIST_KEY + "[0]", "method java.lang.System getenv");

        reinitSecuredResolver(environment);

        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<Map> obs = engine.eval("{(T(java.lang.System)).getenv()}", Map.class).test();
        obs.assertResult(System.getenv());
    }

    @Test
    void should_not_allow_method_when_built_in_whitelist_not_loaded() {
        ConfigurableEnvironment environment = new MockEnvironment()
            .withProperty(EL_WHITELIST_MODE_KEY, "replace") // The configured whitelist replaces the built-in (doesn't contain System.currentTimeMillis()).
            .withProperty(EL_WHITELIST_LIST_KEY + "[0]", "method java.lang.System getenv");

        reinitSecuredResolver(environment);

        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        // System stays resolvable through its whitelisted getenv method: the call itself is refused.
        final TestObserver<Object> obs = engine.eval("{T(java.lang.System).currentTimeMillis()}", Object.class).test();
        obs.assertError(ExpressionEvaluationException.class);
    }

    @Test
    void should_allow_registered_el_function_when_built_in_whitelist_not_loaded() {
        ConfigurableEnvironment environment = new MockEnvironment()
            .withProperty(EL_WHITELIST_MODE_KEY, "replace")
            .withProperty(EL_WHITELIST_LIST_KEY + "[0]", "method java.lang.System getenv");

        reinitSecuredResolver(environment);

        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("input", "hello \"world\"");

        assertThat(engine.evalNow("{#jsonEscape(#input)}", String.class)).isEqualTo("hello \\\"world\\\"");
        assertThat(engine.evalNow("{#xmlEscape(#input)}", String.class)).isEqualTo("hello &quot;world&quot;");
    }

    @Test
    void should_not_allow_direct_type_call_to_escape_function() {
        final TemplateEngine engine = TemplateEngine.templateEngine();

        final TestObserver<Object> obs = engine
            .eval("{T(io.gravitee.el.spel.function.json.escape.JsonEscapeFunction).evaluate('test')}", Object.class)
            .test();
        obs.assertError(ExpressionEvaluationException.class);
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "{T(" + FIXTURES + "StaticMembers).secret}",
            "{T(" + FIXTURES + "StaticMembers).values['key']}",
            "{T(" + FIXTURES + "StaticMembers).holder}",
            "{T(" + FIXTURES + "StaticMembers).HOLDER}",
            "{T(java.lang.System).getenv}",
            "{T(java.lang.System).getenv['PATH']}",
            "{T(java.lang.Runtime).runtime}",
            "{({1,2,3}).iterator}",
        }
    )
    void should_not_call_non_whitelisted_zero_arg_method_through_property_syntax(String expression) {
        reinitSecuredResolver(
            new MockEnvironment()
                .withProperty(EL_WHITELIST_MODE_KEY, "append")
                .withProperty(EL_WHITELIST_LIST_KEY + "[0]", SandboxFixtures.STATIC_MEMBERS_WHITELIST_ENTRY)
        );

        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<Object> obs = engine.eval(expression, Object.class).test();
        obs.assertError(ExpressionEvaluationException.class);
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "{T(" + FIXTURES + "Unlisted)}", "{(new " + FIXTURES + "Unlisted[2])}", "{(#request instanceof T(" + FIXTURES + "Unlisted))}",
        }
    )
    void should_not_resolve_non_whitelisted_types(String expression) {
        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<Object> obs = engine.eval(expression, Object.class).test();
        obs.assertError(ExpressionEvaluationException.class);
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = {
            "{T(java.lang.Math)}                   | java.lang.Math",
            "{T(String)}                           | java.lang.String",
            "{T(int)}                              | int",
            "{T(java.lang.Boolean)}                | java.lang.Boolean",
            "{T(java.util.Base64)}                 | java.util.Base64",
            "{T(java.time.format.DateTimeFormatter)} | java.time.format.DateTimeFormatter",
            // Declares whitelisted methods (currentTimeMillis, nanoTime): resolved, while its other static members stay unreachable.
            "{T(java.lang.System)}                 | java.lang.System",
            "{T(java.time.temporal.ChronoUnit)}    | java.time.temporal.ChronoUnit",
            "{T(java.time.ZoneOffset)}             | java.time.ZoneOffset",
            "{T(java.math.RoundingMode)}           | java.math.RoundingMode",
            // Referenceable types: declared with a `type` entry, none of their methods is whitelisted.
            "{T(Number)}                           | java.lang.Number",
            "{T(CharSequence)}                     | java.lang.CharSequence",
            "{T(java.util.HashMap)}                | java.util.HashMap",
            "{T(java.util.ArrayList)}              | java.util.ArrayList",
            "{T(java.util.Locale)}                 | java.util.Locale",
            "{T(java.nio.charset.StandardCharsets)} | java.nio.charset.StandardCharsets",
            "{T(java.util.concurrent.TimeUnit)}    | java.util.concurrent.TimeUnit",
            "{T(java.math.MathContext)}            | java.math.MathContext",
            "{T(java.time.LocalTime)}              | java.time.LocalTime",
            "{T(java.time.Instant)}                | java.time.Instant",
            "{T(java.time.OffsetTime)}             | java.time.OffsetTime",
            "{T(java.time.Period)}                 | java.time.Period",
            "{T(java.time.format.DecimalStyle)}    | java.time.format.DecimalStyle",
            "{T(java.text.NumberFormat$Style)}     | java.text.NumberFormat$Style",
        }
    )
    void should_resolve_whitelisted_types(String expression, Class<?> expected) {
        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<Class> obs = engine.eval(expression, Class.class).test();
        obs.assertResult(expected);
    }

    @Test
    void should_resolve_type_declaring_a_whitelisted_method_from_configuration() {
        ConfigurableEnvironment environment = new MockEnvironment()
            .withProperty(EL_WHITELIST_MODE_KEY, "append")
            .withProperty(EL_WHITELIST_LIST_KEY + "[0]", SandboxFixtures.STATIC_MEMBERS_WHITELIST_ENTRY);

        reinitSecuredResolver(environment);

        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<Class> obs = engine.eval("{T(" + FIXTURES + "StaticMembers)}", Class.class).test();
        obs.assertResult(SandboxFixtures.StaticMembers.class);
    }

    @Test
    void should_call_whitelisted_static_method_through_property_syntax() {
        ConfigurableEnvironment environment = new MockEnvironment()
            .withProperty(EL_WHITELIST_MODE_KEY, "append")
            .withProperty(EL_WHITELIST_LIST_KEY + "[0]", "method java.lang.System lineSeparator");

        reinitSecuredResolver(environment);

        // Read a property no negative test reads: resolved readers are cached by the property accessor shared by all evaluations.
        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<String> obs = engine.eval("{T(java.lang.System).lineSeparator}", String.class).test();
        obs.assertResult(System.lineSeparator());
    }

    @Test
    void should_forget_constructors_of_a_previous_whitelist() {
        reinitSecuredResolver(
            new MockEnvironment()
                .withProperty(EL_WHITELIST_MODE_KEY, "append")
                .withProperty(EL_WHITELIST_LIST_KEY + "[0]", "new java.lang.IllegalStateException java.lang.String")
        );
        reinitSecuredResolver(null);

        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<Object> obs = engine.eval("{(new java.lang.IllegalStateException('x'))}", Object.class).test();
        obs.assertError(ExpressionEvaluationException.class);
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = {
            "{T(java.lang.Math).PI}                | 3.141592653589793",
            "{T(java.lang.Integer).MAX_VALUE}      | 2147483647",
            "{T(java.time.format.DateTimeFormatter).ISO_LOCAL_DATE.format(T(java.time.LocalDate).of(2026, 12, 9))} | 2026-12-09",
            "{T(java.lang.Math).max(1,2)}          | 2",
            "{T(java.lang.System).currentTimeMillis() > 0} | true",
            "{T(java.time.LocalDate).of(2026, 12, 9).minus(1, T(java.time.temporal.ChronoUnit).DAYS)} | 2026-12-08",
            "{T(java.time.ZonedDateTime).now(T(java.time.ZoneOffset).UTC).zone.id} | Z",
            "{T(java.math.BigDecimal).valueOf(1.235).setScale(2, T(java.math.RoundingMode).HALF_UP)} | 1.24",
            "{#bean.name}                          | gravitee",
            "{#bean.enabled}                       | true",
            "{#record.name}                        | gravitee",
            "{('abc'.length)}                      | 3",
            "{('a:b'.getBytes(T(java.nio.charset.StandardCharsets).UTF_8).length)} | 3",
            "{T(java.time.format.DateTimeFormatter).ofPattern('MMMM', T(java.util.Locale).FRANCE).format(T(java.time.LocalDate).of(2026, 12, 9))} | décembre",
            "{T(java.util.concurrent.TimeUnit).SECONDS} | SECONDS",
            "{#number instanceof T(Number)}        | true",
            "{#text instanceof T(CharSequence)}    | true",
            "{#map instanceof T(java.util.HashMap)} | true",
            "{#list instanceof T(java.util.ArrayList)} | true",
            "{T(java.time.DayOfWeek).SATURDAY}     | SATURDAY",
            "{T(java.time.LocalDate).of(2026, 12, 12).dayOfWeek == T(java.time.DayOfWeek).SATURDAY} | true",
            "{T(java.time.Month).JANUARY}          | JANUARY",
            "{T(java.time.format.FormatStyle).SHORT} | SHORT",
            "{T(java.time.format.TextStyle).FULL}  | FULL",
            "{T(java.time.format.ResolverStyle).STRICT} | STRICT",
            "{T(java.time.temporal.ChronoField).YEAR} | YEAR",
            "{T(java.time.temporal.ChronoUnit).DAYS} | DAYS",
            "{('x'.concat(T(java.time.temporal.ChronoUnit).DAYS))} | xDAYS",
            "{T(java.math.BigInteger).ONE}         | 1",
            "{T(java.util.regex.Pattern).CASE_INSENSITIVE} | 2",
            "{T(java.math.BigDecimal).TEN.divide(new java.math.BigDecimal('3'), T(java.math.MathContext).DECIMAL32)} | 3.333333",
            "{T(java.time.LocalDate).of(2026, 12, 9).atTime(T(java.time.LocalTime).NOON)} | 2026-12-09T12:00",
            "{T(java.time.Instant).EPOCH}          | 1970-01-01T00:00:00Z",
            "{T(java.time.OffsetTime).MIN}         | 00:00+18:00",
            "{T(java.time.Period).ZERO}            | P0D",
            "{T(java.time.format.DecimalStyle).STANDARD.zeroDigit} | 0",
            "{T(java.text.NumberFormat$Style).SHORT} | SHORT",
        }
    )
    void should_keep_reading_properties(String expression, String expected) {
        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("bean", new PropertyBean("gravitee", true));
        engine.getTemplateContext().setVariable("record", new PropertyRecord("gravitee"));
        engine.getTemplateContext().setVariable("number", 42);
        engine.getTemplateContext().setVariable("text", "gravitee");
        engine.getTemplateContext().setVariable("map", new HashMap<>(Map.of("k", "v")));
        engine.getTemplateContext().setVariable("list", new ArrayList<>(List.of("v")));

        final TestObserver<String> obs = engine.eval(expression, String.class).test();
        obs.assertResult(expected);
    }

    @Test
    void should_read_the_accessors_of_a_reactive_response_by_their_plain_name() {
        final HttpResponse response = Mockito.mock(HttpResponse.class);
        when(response.status()).thenReturn(200);
        when(response.reason()).thenReturn("OK");
        when(response.headers()).thenReturn(HttpHeaders.create().add("X-Header", "header-value"));
        when(response.trailers()).thenReturn(HttpHeaders.create().add("X-Trailer", "trailer-value"));

        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("upstreamResponse", response);

        assertSoftly(softly -> {
            softly.assertThat(engine.evalNow("{#upstreamResponse.status == 200}", Boolean.class)).as("status").isTrue();
            softly.assertThat(engine.evalNow("{#upstreamResponse.reason}", String.class)).as("reason").isEqualTo("OK");
            softly
                .assertThat(engine.evalNow("{#upstreamResponse.headers['X-Header']}", String.class))
                .as("headers")
                .isEqualTo("header-value");
            softly
                .assertThat(engine.evalNow("{#upstreamResponse.trailers['X-Trailer']}", String.class))
                .as("trailers")
                .isEqualTo("trailer-value");
        });
    }

    @Test
    void should_read_the_accessors_of_a_proxy_response_by_their_plain_name() {
        final ProxyResponse response = Mockito.mock(ProxyResponse.class);
        when(response.status()).thenReturn(200);
        when(response.headers()).thenReturn(HttpHeaders.create().add("X-Header", "header-value"));

        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("upstreamResponse", response);

        assertSoftly(softly -> {
            softly.assertThat(engine.evalNow("{#upstreamResponse.status == 200}", Boolean.class)).as("status").isTrue();
            softly
                .assertThat(engine.evalNow("{#upstreamResponse.headers['X-Header']}", String.class))
                .as("headers")
                .isEqualTo("header-value");
        });
    }

    @Test
    void should_read_the_accessors_of_a_reactive_request_by_their_plain_name() {
        final MultiValueMap<String, String> parameters = new LinkedMultiValueMap<>();
        parameters.add("q", "query-value");
        final MultiValueMap<String, String> pathParameters = new LinkedMultiValueMap<>();
        pathParameters.add("id", "path-param-value");

        final HttpRequest request = Mockito.mock(HttpRequest.class);
        when(request.id()).thenReturn("request-id");
        when(request.transactionId()).thenReturn("transaction-id");
        when(request.uri()).thenReturn("/products/foo?q=query-value");
        when(request.path()).thenReturn("/products/foo");
        when(request.pathInfo()).thenReturn("/foo");
        when(request.contextPath()).thenReturn("/products");
        when(request.parameters()).thenReturn(parameters);
        when(request.pathParameters()).thenReturn(pathParameters);
        when(request.headers()).thenReturn(HttpHeaders.create().add("X-Header", "header-value"));
        when(request.method()).thenReturn(HttpMethod.GET);
        when(request.scheme()).thenReturn("https");
        when(request.host()).thenReturn("api.gravitee.io");
        when(request.version()).thenReturn(HttpVersion.HTTP_1_1);
        when(request.timestamp()).thenReturn(1234L);
        when(request.remoteAddress()).thenReturn("10.0.0.1");
        when(request.localAddress()).thenReturn("10.0.0.2");

        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", request);

        assertSoftly(softly -> {
            softly.assertThat(engine.evalNow("{#request.id}", String.class)).as("id").isEqualTo("request-id");
            softly.assertThat(engine.evalNow("{#request.transactionId}", String.class)).as("transactionId").isEqualTo("transaction-id");
            softly.assertThat(engine.evalNow("{#request.uri}", String.class)).as("uri").isEqualTo("/products/foo?q=query-value");
            softly.assertThat(engine.evalNow("{#request.path}", String.class)).as("path").isEqualTo("/products/foo");
            softly.assertThat(engine.evalNow("{#request.pathInfo}", String.class)).as("pathInfo").isEqualTo("/foo");
            softly.assertThat(engine.evalNow("{#request.contextPath}", String.class)).as("contextPath").isEqualTo("/products");
            softly.assertThat(engine.evalNow("{#request.parameters['q'][0]}", String.class)).as("parameters").isEqualTo("query-value");
            softly
                .assertThat(engine.evalNow("{#request.pathParameters['id'][0]}", String.class))
                .as("pathParameters")
                .isEqualTo("path-param-value");
            softly.assertThat(engine.evalNow("{#request.headers['X-Header']}", String.class)).as("headers").isEqualTo("header-value");
            softly.assertThat(engine.evalNow("{#request.method}", String.class)).as("method").isEqualTo("GET");
            softly.assertThat(engine.evalNow("{#request.scheme}", String.class)).as("scheme").isEqualTo("https");
            softly.assertThat(engine.evalNow("{#request.host}", String.class)).as("host").isEqualTo("api.gravitee.io");
            softly.assertThat(engine.evalNow("{#request.version}", String.class)).as("version").isEqualTo("HTTP_1_1");
            softly.assertThat(engine.evalNow("{#request.timestamp}", Long.class)).as("timestamp").isEqualTo(1234L);
            softly.assertThat(engine.evalNow("{#request.remoteAddress}", String.class)).as("remoteAddress").isEqualTo("10.0.0.1");
            softly.assertThat(engine.evalNow("{#request.localAddress}", String.class)).as("localAddress").isEqualTo("10.0.0.2");
        });
    }

    @Test
    void should_render_the_mock_policy_content_with_a_reactive_request() {
        final HttpRequest request = Mockito.mock(HttpRequest.class);
        when(request.path()).thenReturn("/products/foo");

        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", request);

        assertThat(engine.evalNow("{\"requested_path\":\"{#request.path}\"}", String.class))
            .isEqualTo("{\"requested_path\":\"/products/foo\"}");
    }

    public static class PropertyBean {

        private final String name;
        private final boolean enabled;

        PropertyBean(String name, boolean enabled) {
            this.name = name;
            this.enabled = enabled;
        }

        public String getName() {
            return name;
        }

        public boolean isEnabled() {
            return enabled;
        }
    }

    public record PropertyRecord(String name) {}

    @Test
    void should_ignore_unknown_whitelisted_classes_or_methods() {
        ConfigurableEnvironment environment = new MockEnvironment()
            .withProperty(EL_WHITELIST_MODE_KEY, "append")
            .withProperty(EL_WHITELIST_LIST_KEY + "[0]", "class io.gravitee.Unknown")
            .withProperty(EL_WHITELIST_LIST_KEY + "[1]", "method java.lang.Math unknown");

        reinitSecuredResolver(environment);

        final TemplateEngine engine = TemplateEngine.templateEngine();

        final TestObserver<Integer> obs = engine.eval("{T(java.lang.Math).abs(60)}", Integer.class).test();
        obs.assertResult(60);
    }

    @Test
    void should_allow_constructors_from_whitelisted_classes() {
        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<String> obs = engine.eval("{(new java.lang.String(\"Gravitee\"))}", String.class).test();
        obs.assertResult("Gravitee");
    }

    @Test
    void should_not_allow_constructors_from_unknown_classes() {
        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<Object> obs = engine.eval("{(new java.lang.Thread())}", Object.class).test();
        obs.assertError(ExpressionEvaluationException.class);
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "{(new " + FIXTURES + "StringConstructed('x'))}",
            "{(new " + FIXTURES + "StringConstructed[]{'x'})[0]}",
            "{(new " + FIXTURES + "FactoryBuilt[]{'x'})[0]}",
            "{(new java.io.File('/tmp/x'))}",
            "{(new java.io.File[]{'/tmp/x'})[0]}",
            "{(new java.net.URL[]{'http://localhost'})[0]}",
            "{(new org.springframework.context.support.ClassPathXmlApplicationContext[]{'file:/nonexistent.xml'})[0]}",
        }
    )
    void should_not_instantiate_non_whitelisted_types(String expression) {
        SandboxFixtures.StringConstructed.INSTANCES.set(0);
        SandboxFixtures.FactoryBuilt.INSTANCES.set(0);

        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<Object> obs = engine.eval(expression, Object.class).test();

        obs.assertError(ExpressionEvaluationException.class);
        assertSoftly(softly -> {
            softly.assertThat(SandboxFixtures.StringConstructed.INSTANCES).as("instances built by constructor").hasValue(0);
            softly.assertThat(SandboxFixtures.FactoryBuilt.INSTANCES).as("instances built by factory").hasValue(0);
        });
    }

    @ParameterizedTest
    @ValueSource(strings = { "{(new " + FIXTURES + "StringConstructed[]{'x'})[0]}", "{(new " + FIXTURES + "FactoryBuilt[]{'x'})[0]}" })
    void should_not_build_array_elements_of_a_referenceable_type_from_a_string(String expression) {
        reinitSecuredResolver(
            new MockEnvironment()
                .withProperty(EL_WHITELIST_MODE_KEY, "append")
                .withProperty(EL_WHITELIST_LIST_KEY + "[0]", "type " + FIXTURES + "StringConstructed")
                .withProperty(EL_WHITELIST_LIST_KEY + "[1]", "type " + FIXTURES + "FactoryBuilt")
        );
        SandboxFixtures.StringConstructed.INSTANCES.set(0);
        SandboxFixtures.FactoryBuilt.INSTANCES.set(0);

        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<Object> obs = engine.eval(expression, Object.class).test();

        obs.assertError(ExpressionEvaluationException.class);
        assertSoftly(softly -> {
            softly
                .assertThat(engine.evalNow("{(new " + FIXTURES + "StringConstructed[1]).length}", Integer.class))
                .as("empty array of the referenceable type")
                .isEqualTo(1);
            softly.assertThat(SandboxFixtures.StringConstructed.INSTANCES).as("instances built by constructor").hasValue(0);
            softly.assertThat(SandboxFixtures.FactoryBuilt.INSTANCES).as("instances built by factory").hasValue(0);
        });
    }

    @Test
    void should_reject_constructor_reference_without_matching_constructor() {
        final TemplateEngine engine = TemplateEngine.templateEngine();
        final Maybe<Object> evaluation = engine.eval("{(new java.util.Base64(1))}", Object.class);

        assertThat(catchThrowable(evaluation::blockingGet))
            .as("a type without matching constructor must be refused, not fail on a null executor")
            .isInstanceOf(ExpressionEvaluationException.class)
            .cause()
            .hasMessageContaining("Failed to resolve constructor");
    }

    @ParameterizedTest
    @CsvSource(
        delimiter = '|',
        value = {
            "{(new String[]{'a','b'})[1]}                                | b",
            "{(new int[]{1,2})[1]}                                       | 2",
            "{({1,2,3})[2]}                                              | 3",
            "{T(java.time.ZonedDateTime).now('Europe/Paris').zone.id}    | Europe/Paris",
            "{T(java.time.LocalDateTime).now().atZone('UTC').zone.id}    | UTC",
            "{T(java.time.ZonedDateTime).now(T(java.util.TimeZone).getTimeZone('UTC')).zone.id} | UTC",
            "{T(java.util.Date).from(T(java.time.ZonedDateTime).now()) != null} | true",
            "{T(java.time.LocalDateTime).of(2026, 12, 9, 10, 30).atOffset('+02:00').offset.id} | +02:00",
            "{T(java.time.LocalDateTime).ofEpochSecond(0, 0, 'Z')}      | 1970-01-01T00:00",
        }
    )
    void should_keep_building_values_from_literals(String expression, String expected) {
        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<String> obs = engine.eval(expression, String.class).test();
        obs.assertResult(expected);
    }

    @ParameterizedTest
    @CsvSource(delimiter = '|', value = { "{#value} | {k=v}", "prefix {#value} | prefix {k=v}" })
    void should_render_any_object_as_string(String expression, String expected) {
        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("value", Map.of("k", "v"));

        final TestObserver<String> obs = engine.eval(expression, String.class).test();
        obs.assertResult(expected);
    }

    @Test
    void should_render_objects_without_string_form_through_their_identity_and_arrays_through_their_elements() {
        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("bytes", new byte[] { 1, 2 });
        engine.getTemplateContext().setVariable("thing", new Object());

        assertSoftly(softly -> {
            softly.assertThat(engine.evalNow("{#thing}", String.class)).as("object result").startsWith("java.lang.Object@");
            softly
                .assertThat(engine.evalNow("{('x'.concat(#thing))}", String.class))
                .as("object passed as a String argument")
                .startsWith("xjava.lang.Object@");
            softly.assertThat(engine.evalNow("{#bytes}", String.class)).as("byte array result").isEqualTo("1,2");
            softly
                .assertThat(engine.evalNow("{('x'.concat(#bytes))}", String.class))
                .as("byte array passed as a String argument")
                .isEqualTo("x1,2");
        });
    }

    @Test
    void should_convert_date_times_to_local_dates() {
        final TemplateEngine engine = TemplateEngine.templateEngine();
        ZonedDateTime zonedDateTime = ZonedDateTime.of(2026, 12, 9, 10, 30, 0, 0, ZoneOffset.UTC);
        engine.getTemplateContext().setVariable("zdt", zonedDateTime);
        engine.getTemplateContext().setVariable("ldt", zonedDateTime.toLocalDateTime());

        assertSoftly(softly -> {
            softly
                .assertThat(engine.evalNow("{#zdt}", LocalDate.class))
                .as("ZonedDateTime to LocalDate")
                .isEqualTo(LocalDate.of(2026, 12, 9));
            softly
                .assertThat(engine.evalNow("{#ldt}", LocalDate.class))
                .as("LocalDateTime to LocalDate")
                .isEqualTo(LocalDate.of(2026, 12, 9));
        });
    }

    @Test
    void should_allow_constructors_from_whitelisted_constructors() {
        ConfigurableEnvironment environment = new MockEnvironment()
            .withProperty(EL_WHITELIST_MODE_KEY, "append")
            .withProperty(EL_WHITELIST_LIST_KEY + "[0]", "new java.lang.Exception java.lang.String");

        reinitSecuredResolver(environment);

        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<Exception> obs = engine.eval("{(new java.lang.Exception(\"Gravitee\"))}", Exception.class).test();
        obs.assertValue(e -> "Gravitee".equals(e.getMessage()));
    }

    @Test
    void should_not_allow_constructors_others_than_whitelisted() {
        ConfigurableEnvironment environment = new MockEnvironment()
            .withProperty(EL_WHITELIST_MODE_KEY, "append")
            .withProperty(EL_WHITELIST_LIST_KEY + "[0]", "new java.lang.Exception java.lang.String");

        reinitSecuredResolver(environment);

        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<Exception> obs = engine.eval("{(new java.lang.Exception())}", Exception.class).test();
        obs.assertError(ExpressionEvaluationException.class);
    }

    @Test
    void should_evaluate_simple_content_with_newline() {
        final String expression = "{\n  \"status\": \"OK\"\n}";
        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<String> obs = engine.eval(expression, String.class).test();
        obs.assertResult(expression);
    }

    @Test
    void should_evaluate_simple_content_with_tab() {
        String expression = "{\t\"status\": \"OK\"  }";
        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<String> obs = engine.eval(expression, String.class).test();
        obs.assertResult(expression);
    }

    @Test
    void should_evaluate_simple_content_with_space() {
        String expression = "{ \"status\": \"OK\"  }";
        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<String> obs = engine.eval(expression, String.class).test();
        obs.assertResult(expression);
    }

    @Test
    void should_read_map_value_with_dot() {
        final MultiValueMap<String, String> parameters = new LinkedMultiValueMap<>();
        parameters.put("param", Collections.singletonList("myparam"));

        when(request.parameters()).thenReturn(parameters);

        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        TestObserver<MultiValueMap> paramsObs = engine.eval("{#request.params}", MultiValueMap.class).test();

        paramsObs.assertResult(parameters);

        engine.eval("{#request.params['param']}", String.class).test().assertResult("myparam");
        engine.eval("{#request.params.param}", String.class).test().assertResult("myparam");

        io.gravitee.gateway.api.Request req = Mockito.mock(io.gravitee.gateway.api.Request.class);
        Response res = Mockito.mock(Response.class);
        SimpleExecutionContext simpleExecutionContext = new SimpleExecutionContext(req, res);
        simpleExecutionContext.setAttribute("gravitee.attribute.api", "my-api-id");
        engine.getTemplateContext().setVariable("context", simpleExecutionContext);

        engine.eval("{#context.attributes['api']}", String.class).test().assertResult("my-api-id");
        engine.eval("{#context.attributes.api}", String.class).test().assertResult("my-api-id");
        engine.eval("{#context.attributes['application']}", String.class).test().assertNoValues().assertComplete();
        engine.eval("{#context.attributes.application}", String.class).test().assertNoValues().assertComplete();
    }

    @Test
    void should_evaluate_with_brackets() {
        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<Boolean> obs = engine.eval("{ (#timestamp > 2) && (#timestamp < 2) }", Boolean.class).test();
        obs.assertResult(false);
    }

    @Test
    void should_evaluate_base64_encoding() {
        String original = "original";
        final String expected = Base64.getEncoder().encodeToString(original.getBytes());
        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine
            .eval("{ T(java.util.Base64).getEncoder().encodeToString('original'.getBytes()) }", String.class)
            .test()
            .assertResult(expected);
    }

    @Test
    void should_evaluate_base64_decoding() {
        String original = "original";
        final String encoded = Base64.getEncoder().encodeToString(original.getBytes());
        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine
            .eval("{(new java.lang.String(T(java.util.Base64).getDecoder().decode('" + encoded + "'))) }", String.class)
            .test()
            .assertResult(original);
    }

    @Test
    void should_evaluate_boolean_without_braces() {
        final TemplateEngine engine = TemplateEngine.templateEngine();
        final TestObserver<Boolean> obs = engine.eval("true", Boolean.class).test();
        obs.assertResult(true);
    }

    private void reinitSecuredResolver(Environment environment) {
        SecuredResolverTestInitializer.reinit(environment);
    }

    @Test
    void should_throw_parsing_exception_with_wrong_expression() {
        String wrongExpression = "{#";
        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.eval(wrongExpression, Boolean.class).test().assertFailure(IllegalArgumentException.class);
    }

    @Test
    void should_get_first_header() {
        final List<CharSequence> values = new ArrayList<>();
        values.add("my_api_host");
        values.add("value2");
        final HttpHeaders headers = HttpHeaders.create().add("X-Gravitee-Endpoint", values);

        when(request.headers()).thenReturn(headers);

        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        final TestObserver<String> obs = engine.eval("{ #request.headers.getFirst('X-Gravitee-Endpoint') }", String.class).test();
        obs.assertValue("my_api_host");
    }

    @Test
    void should_convert_to_single_value_map() {
        final List<CharSequence> values = new ArrayList<>();
        values.add("my_api_host");
        values.add("value2");
        final HttpHeaders headers = HttpHeaders.create().add("X-Gravitee-Endpoint", values).add("X-Gravitee-Other", "value");

        when(request.headers()).thenReturn(headers);

        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        TestObserver<LinkedHashMap> result = engine.eval("{ #request.headers.toSingleValueMap() }", LinkedHashMap.class).test();
        result.assertValue(v ->
            v.containsKey("X-Gravitee-Endpoint") &&
            v.get("X-Gravitee-Endpoint").equals("my_api_host") &&
            v.containsKey("X-Gravitee-Other") &&
            v.get("X-Gravitee-Other").equals("value")
        );
    }

    @Test
    void should_headers_contains_all_keys() {
        final HttpHeaders headers = HttpHeaders.create().add("Header1", "value1").add("Header2", "value2");
        when(request.headers()).thenReturn(headers);

        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        assertTrue(engine.evalNow("{ #request.headers.containsAllKeys({'Header1', 'Header2'}) }", Boolean.class));
        assertFalse(engine.evalNow("{ #request.headers.containsAllKeys({'Header1', 'Header2', 'Header3'}) }", Boolean.class));
    }

    @Test
    void should_get_value_as_boolean() {
        final HttpHeaders headers = HttpHeaders.create().add("X-Gravitee-Endpoint", "true");

        when(request.headers()).thenReturn(headers);

        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        engine.eval("{#request.headers['X-Gravitee-Endpoint'] != null}", Boolean.class).test().assertValue(true);
        engine
            .eval(
                "{#request.headers['X-Gravitee-Endpoint'] != null && #request.headers['X-Gravitee-Endpoint'][0] == \"true\"}",
                Boolean.class
            )
            .test()
            .assertValue(true);
        engine
            .eval(
                "{#request.headers['X-Gravitee-Endpoint'] != null && #request.headers['X-Gravitee-Endpoint'][0] == \"false\"}",
                Boolean.class
            )
            .test()
            .assertValue(false);
        engine.eval("{#request.headers['X-Gravitee-No-Present'] != null}", Boolean.class).test().assertValue(false);
    }

    @Test
    void should_evaluate_simple_regex() {
        String pathInfo = "/user";
        String regex = "^\\/user";

        Pattern pattern = java.util.regex.Pattern.compile(regex);
        Matcher matcher = pattern.matcher(pathInfo);
        assertTrue(matcher.matches());

        when(request.pathInfo()).thenReturn(pathInfo);
        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        assertTrue(engine.evalNow("{#request.pathInfo.matches('" + regex + "')}", Boolean.class));
    }

    @Test
    void should_evaluate_regex_with_quantifiers() {
        String pathInfo = "/user/01234567-abcd-abcd-abcd-012345678912/file";
        String regex = "^\\/user\\/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}(\\/file)?$";

        Pattern pattern = java.util.regex.Pattern.compile(regex);
        Matcher matcher = pattern.matcher(pathInfo);
        assertTrue(matcher.matches());

        when(request.pathInfo()).thenReturn(pathInfo);
        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        assertTrue(engine.evalNow("{#request.pathInfo.matches('" + regex + "')}", Boolean.class));
    }

    @ParameterizedTest
    @ValueSource(
        strings = {
            "/api/[0-9]{2}/(.*)",
            "/api/[0-9]{217}/(.*)",
            "{",
            "{\n  \"status\": \"OK\"\n}",
            "{\t\"status\": \"OK\"  }",
            "{ \"status\": \"OK\"  }",
            "{ \"status\": \"{2}\"  }",
            "{ \"status\": \"'{2}'\"  }",
        }
    )
    void should_evaluate_simple_string_without_expressions(String expression) {
        final String evaluatedExpression = TemplateEngine.templateEngine().evalNow(expression, String.class);
        assertEquals(expression, evaluatedExpression);
    }

    private static Stream<Arguments> expressionsWithoutVariables() {
        return Stream.of(
            Arguments.of("{2} {('abc'.matches('[0-9]{2}'))} {3}", "{2} false {3}"),
            Arguments.of("{2} {a} {('78'.matches('[0-9]{2}'))} {3}", "{2} {a} true {3}"),
            Arguments.of("{2} {('718'.matches('[0-9]{2}'))} {3}", "{2} false {3}"),
            Arguments.of("{T(java.lang.String).format(\"%scd\", \"ab\")}", "abcd"),
            Arguments.of("{T(java.lang.String).format(\"%scd\", \"{2}\")}", "{2}cd"),
            Arguments.of("{  T ( java.lang.String ).format(\"%scd\", \"ab\")}", "abcd"),
            Arguments.of("{ T ( java.lang.String ).format(\"%scd\", \"{2}\")}", "{2}cd"),
            Arguments.of("{1 == 1}", "{1 == 1}"),
            Arguments.of("{(1 == 1)}", "true"),
            Arguments.of("{(12 == 1)}", "false")
        );
    }

    @ParameterizedTest
    @MethodSource("expressionsWithoutVariables")
    void should_evaluate_string_with_expression(String expression, String expectedResult) {
        final String evaluatedExpression = TemplateEngine.templateEngine().evalNow(expression, String.class);
        assertEquals(expectedResult, evaluatedExpression);
    }

    private static Stream<Arguments> expressionsWithVariables() {
        return Stream.of(
            Arguments.of("{2} {#request.pathInfo.matches('[0-9]{2}')} {3}", "{2} false {3}"),
            Arguments.of("{2} {#request.pathInfo.matches('/my/path/[A-Z]{1}[0-9]{2}')} {3}", "{2} true {3}"),
            Arguments.of("{2} {#request.pathInfo.matches('/my/path/[A-Z]{2}[0-9]{2}')} {3}", "{2} false {3}"),
            Arguments.of("{2} {  #  request.pathInfo.matches ( '/my/path/[A-Z]{1}[0-9]{2}')} {3}", "{2} true {3}"),
            Arguments.of("{2} {  #  request.pathInfo.matches ( '/my/path/[A-Z]{2}[0-9]{2}')} {3}", "{2} false {3}"),
            Arguments.of("{ '/my/path/A58' == #request.pathInfo}", "{ '/my/path/A58' == #request.pathInfo}"),
            Arguments.of("{('/my/path/A58'==#request.pathInfo)}", "true"),
            Arguments.of("{('/my/path/A59'==#request.pathInfo)}", "false"),
            Arguments.of("{T(java.lang.String).format(\"XX%sXX\", #request.pathInfo)}", "XX/my/path/A58XX"),
            Arguments.of("{T(java.lang.String).format(\"XX%sXX\", {#request.pathInfo})}", "XX/my/path/A58XX")
        );
    }

    @ParameterizedTest
    @MethodSource("expressionsWithVariables")
    void should_evaluate_string_with_expression_containing_variables(String expression, String expectedResult) {
        lenient().when(request.pathInfo()).thenReturn("/my/path/A58");
        final TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("request", new EvaluableRequest(request));

        final String evaluatedExpression = engine.evalNow(expression, String.class);
        assertEquals(expectedResult, evaluatedExpression);
    }

    private static Stream<Arguments> expressionsWithReturnType() {
        return Stream.of(
            Arguments.of("{#test.call()}", true, Boolean.class),
            Arguments.of("{#test.call().isEmpty() == false}", "hello", Boolean.class),
            Arguments.of("{#test.call()}", "hello", String.class),
            Arguments.of("{#test.call()}", 123, Integer.class),
            Arguments.of("{#test.call()}", 123L, Long.class),
            Arguments.of("{#test.call()}", 12.3f, Float.class),
            Arguments.of("{#test.call()}", (short) 1, Short.class),
            Arguments.of("{#test.call()}", List.of("hello"), List.class),
            Arguments.of("{#test.call()}", new String[] { "string" }, String[].class)
        );
    }

    @ParameterizedTest
    @MethodSource("expressionsWithReturnType")
    void should_evaluate_with_expected_return_type(String expression, Object returnedValue, Class<?> expectedReturnType) {
        ConfigurableEnvironment environment = new MockEnvironment()
            .withProperty(EL_WHITELIST_MODE_KEY, "append")
            .withProperty(EL_WHITELIST_LIST_KEY + "[0]", "class io.gravitee.el.spel.context.MyFunctionWrapper");

        reinitSecuredResolver(environment);

        final TemplateEngine engine = TemplateEngine.templateEngine();

        engine.getTemplateContext().setVariable("test", new MyFunctionWrapper(returnedValue));

        final Object evaluatedExpression = engine.evalNow(expression, expectedReturnType);
        assertThat(evaluatedExpression.getClass()).isAssignableTo(expectedReturnType);
    }

    @Test
    void should_create_template_engine_from_another_template_engine() {
        TestDeferredFunctionHolder deferredFunctionHolder = new TestDeferredFunctionHolder();
        Maybe<String> defferedValue = Maybe.just("defferedValue");

        final TemplateEngine originalEngine = TemplateEngine.templateEngine();
        final SpelTemplateContext originalTemplateContext = (SpelTemplateContext) originalEngine.getTemplateContext();
        originalTemplateContext.setVariable("test", "hello");
        originalTemplateContext.setDeferredFunctionHolderVariable("defferedFunction", deferredFunctionHolder);
        originalTemplateContext.setDeferredVariable("defferedVariable", defferedValue);

        final TemplateEngine clonedEngine = TemplateEngine.fromTemplateEngine(originalEngine);
        SpelTemplateContext clonedTemplateContext = (SpelTemplateContext) clonedEngine.getTemplateContext();

        assertThat(clonedEngine).isNotSameAs(originalEngine);
        assertThat(clonedTemplateContext).isNotSameAs(originalTemplateContext);
        assertThat(clonedTemplateContext.getVariables()).isNotSameAs(originalTemplateContext.getVariables());
        assertThat(clonedTemplateContext.getDeferredVariables()).isNotSameAs(originalTemplateContext.getDeferredVariables());
        assertThat(clonedTemplateContext.getDeferredFunctionsHolders()).isNotSameAs(originalTemplateContext.getDeferredFunctionsHolders());

        assertThat(clonedTemplateContext.getVariables())
            .contains(Map.entry("test", "hello"), Map.entry("defferedFunction", deferredFunctionHolder));
        assertThat(clonedTemplateContext.getDeferredVariables()).contains(Map.entry("defferedVariable", defferedValue));
        assertThat(clonedTemplateContext.getDeferredFunctionsHolders()).contains(Map.entry("defferedFunction", deferredFunctionHolder));
    }

    @Test
    void should_evaluate_built_in_escape_functions_on_a_cloned_engine() {
        final TemplateEngine originalEngine = TemplateEngine.templateEngine();

        final TemplateEngine clonedEngine = TemplateEngine.fromTemplateEngine(originalEngine);

        clonedEngine.eval("{#jsonEscape('\"')}", String.class).test().assertResult("\\\"");
        clonedEngine.eval("{#xmlEscape('<')}", String.class).test().assertResult("&lt;");
    }

    @Test
    void should_evaluate_a_variable_copied_from_the_original_on_a_cloned_engine() {
        final TemplateEngine originalEngine = TemplateEngine.templateEngine();
        originalEngine.getTemplateContext().setVariable("payload", "val\"ue");

        final TemplateEngine clonedEngine = TemplateEngine.fromTemplateEngine(originalEngine);

        clonedEngine.eval("{#jsonEscape(#payload)}", String.class).test().assertResult("val\\\"ue");
    }

    @Test
    void should_not_affect_the_original_when_mutating_a_variable_on_the_clone() {
        final TemplateEngine originalEngine = TemplateEngine.templateEngine();
        originalEngine.getTemplateContext().setVariable("payload", "val\"ue");
        final TemplateEngine clonedEngine = TemplateEngine.fromTemplateEngine(originalEngine);

        clonedEngine.getTemplateContext().setVariable("payload", "changed");

        assertThat(originalEngine.getTemplateContext().lookupVariable("payload")).isEqualTo("val\"ue");
    }

    @Test
    void should_json_escape_a_context_variable() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("userInput", "say \"hello\"");

        final TestObserver<String> obs = engine.eval("{#jsonEscape(#userInput)}", String.class).test();
        obs.assertResult("say \\\"hello\\\"");
    }

    @Test
    void should_emit_nothing_when_json_escaping_a_null_context_variable() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("userInput", null);

        final TestObserver<String> obs = engine.eval("{#jsonEscape(#userInput)}", String.class).test();
        obs.assertComplete();
        assertThat(obs.values()).isEmpty();
    }

    @Test
    void should_xml_escape_a_context_variable() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("xml", "<b>a & b</b>");

        final TestObserver<String> obs = engine.eval("{#xmlEscape(#xml)}", String.class).test();
        obs.assertResult("&lt;b&gt;a &amp; b&lt;/b&gt;");
    }

    @Test
    void should_emit_nothing_when_xml_escaping_a_null_context_variable() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("xml", null);

        final TestObserver<String> obs = engine.eval("{#xmlEscape(#xml)}", String.class).test();
        obs.assertComplete();
        assertThat(obs.values()).isEmpty();
    }

    @Test
    void should_json_escape_the_result_of_xml_escape_when_nested() {
        TemplateEngine engine = TemplateEngine.templateEngine();

        final TestObserver<String> obs = engine.eval("{#jsonEscape(#xmlEscape('<b>\"hi\"</b>'))}", String.class).test();
        obs.assertResult("&lt;b&gt;&quot;hi&quot;&lt;\\/b&gt;");
    }

    @Test
    void should_xml_escape_the_result_of_json_escape_when_nested() {
        TemplateEngine engine = TemplateEngine.templateEngine();

        final TestObserver<String> obs = engine.eval("{#xmlEscape(#jsonEscape('\"hello\"'))}", String.class).test();
        obs.assertResult("\\&quot;hello\\&quot;");
    }

    @Test
    void should_json_escape_twice_when_double_nested() {
        TemplateEngine engine = TemplateEngine.templateEngine();

        final TestObserver<String> obs = engine.eval("{#jsonEscape(#jsonEscape('\"'))}", String.class).test();
        obs.assertResult("\\\\\\\"");
    }

    @Test
    void should_json_escape_a_literal_via_eval_now() {
        TemplateEngine engine = TemplateEngine.templateEngine();

        assertThat(engine.evalNow("{#jsonEscape('say \"hi\"')}", String.class)).isEqualTo("say \\\"hi\\\"");
    }

    @Test
    void should_xml_escape_a_literal_via_eval_now() {
        TemplateEngine engine = TemplateEngine.templateEngine();

        assertThat(engine.evalNow("{#xmlEscape('<tag>')}", String.class)).isEqualTo("&lt;tag&gt;");
    }

    @Test
    void should_return_null_when_json_escaping_null_via_eval_now() {
        TemplateEngine engine = TemplateEngine.templateEngine();

        assertThat(engine.evalNow("{#jsonEscape(null)}", String.class)).isNull();
    }

    @Test
    void should_return_null_when_xml_escaping_null_via_eval_now() {
        TemplateEngine engine = TemplateEngine.templateEngine();

        assertThat(engine.evalNow("{#xmlEscape(null)}", String.class)).isNull();
    }

    @Test
    void should_json_escape_a_context_variable_via_eval_now() {
        TemplateEngine engine = TemplateEngine.templateEngine();
        engine.getTemplateContext().setVariable("msg", "say \"hi\"");

        assertThat(engine.evalNow("{#jsonEscape(#msg)}", String.class)).isEqualTo("say \\\"hi\\\"");
    }
}
