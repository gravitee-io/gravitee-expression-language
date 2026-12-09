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

import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.temporal.TemporalAccessor;
import java.util.*;
import org.springframework.core.convert.ConversionService;
import org.springframework.core.convert.support.DefaultConversionService;
import org.springframework.expression.*;
import org.springframework.expression.spel.support.*;

/**
 * @author Jeoffrey HAEYAERT (jeoffrey.haeyaert at graviteesource.com)
 * @author GraviteeSource Team
 */
public class SecuredEvaluationContext implements EvaluationContext {

    // Secured constructor resolver to only allow whitelisted constructors.
    private static final List<ConstructorResolver> constructorResolvers = Collections.singletonList(new SecuredContructorResolver());

    // Read only property access, static members restricted to the whitelist.
    private static final List<PropertyAccessor> propertyAccessors = Arrays.asList(
        new SecuredPropertyAccessor(),
        new HttpHeadersPropertyAccessor(),
        new ReadOnlyMapAccessor()
    );

    // Secure method resolver to allow only whitelisted methods.
    private static final List<MethodResolver> methodResolvers = Collections.singletonList(new SecuredMethodResolver());

    // Only types declaring whitelisted members (and primitives, boxed primitives, String) can be referenced.
    private static final TypeLocator typeLocator = new SecuredTypeLocator();

    // Standards.
    private static final TypeConverter typeConverter = new StandardTypeConverter(newConversionService());
    private static final TypeComparator typeComparator = new StandardTypeComparator();
    private static final OperatorOverloader operatorOverloader = new StandardOperatorOverloader();

    protected TypedValue rootObject;

    private final Map<String, Object> variables = new HashMap<>();

    /**
     * Only explicit value conversions are kept, plus the few conversions expressions rely on: any object rendered through
     * {@link Object#toString()} (enums through their name), zones read from a string or a {@link TimeZone}, {@link Date} and
     * {@link GregorianCalendar} to their {@code java.time} counterpart, and date-time values read from one another (a
     * {@link ZonedDateTime} to a {@link LocalDate}, for instance).
     */
    private static ConversionService newConversionService() {
        DefaultConversionService conversionService = new DefaultConversionService();
        conversionService.removeConvertible(Object.class, Object.class);
        conversionService.addConverter(Object.class, String.class, Object::toString);
        // Takes precedence over the Object one, which disables Spring's enum converter for enums implementing an interface.
        conversionService.addConverter(Enum.class, String.class, Enum::name);
        conversionService.addConverter(String.class, ZoneId.class, ZoneId::of);
        conversionService.addConverter(String.class, ZoneOffset.class, ZoneOffset::of);
        conversionService.addConverter(TimeZone.class, ZoneId.class, TimeZone::toZoneId);
        conversionService.addConverter(GregorianCalendar.class, ZonedDateTime.class, GregorianCalendar::toZonedDateTime);
        conversionService.addConverter(Date.class, Instant.class, Date::toInstant);
        conversionService.addConverter(Instant.class, Date.class, Date::from);
        conversionService.addConverter(TemporalAccessor.class, Instant.class, Instant::from);
        conversionService.addConverter(TemporalAccessor.class, LocalDate.class, LocalDate::from);
        conversionService.addConverter(TemporalAccessor.class, LocalDateTime.class, LocalDateTime::from);
        conversionService.addConverter(TemporalAccessor.class, LocalTime.class, LocalTime::from);
        conversionService.addConverter(TemporalAccessor.class, OffsetDateTime.class, OffsetDateTime::from);
        conversionService.addConverter(TemporalAccessor.class, OffsetTime.class, OffsetTime::from);
        conversionService.addConverter(TemporalAccessor.class, ZonedDateTime.class, ZonedDateTime::from);
        conversionService.addConverter(new ReactiveValueConverter());
        return conversionService;
    }

    public SecuredEvaluationContext() {
        // No root object by default.
        rootObject = TypedValue.NULL;
    }

    @Override
    public TypedValue getRootObject() {
        return this.rootObject;
    }

    @Override
    public List<PropertyAccessor> getPropertyAccessors() {
        return propertyAccessors;
    }

    @Override
    public List<ConstructorResolver> getConstructorResolvers() {
        return constructorResolvers;
    }

    @Override
    public List<MethodResolver> getMethodResolvers() {
        return methodResolvers;
    }

    @Override
    public BeanResolver getBeanResolver() {
        // No bean resolver allowed.
        return null;
    }

    @Override
    public TypeLocator getTypeLocator() {
        return typeLocator;
    }

    @Override
    public TypeConverter getTypeConverter() {
        return typeConverter;
    }

    @Override
    public TypeComparator getTypeComparator() {
        return typeComparator;
    }

    @Override
    public OperatorOverloader getOperatorOverloader() {
        return operatorOverloader;
    }

    @Override
    public void setVariable(String name, Object value) {
        this.variables.put(name, value);
    }

    @Override
    public Object lookupVariable(String name) {
        return this.variables.get(name);
    }

    void putVariables(Map<String, Object> variables) {
        this.variables.putAll(variables);
    }

    Map<String, Object> getVariables() {
        return this.variables;
    }
}
