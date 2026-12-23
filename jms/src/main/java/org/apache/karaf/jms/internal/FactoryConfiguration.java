/*
 * Licensed to the Apache Software Foundation (ASF) under one or more
 * contributor license agreements.  See the NOTICE file distributed with
 * this work for additional information regarding copyright ownership.
 * The ASF licenses this file to You under the Apache License, Version 2.0
 * (the "License"); you may not use this file except in compliance with
 * the License.  You may obtain a copy of the License at
 *
 *      http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package org.apache.karaf.jms.internal;

import java.util.Collections;
import java.util.Dictionary;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.Map;

import org.apache.karaf.jms.ConnectionFactoryProvider;
import org.osgi.service.cm.ConfigurationException;

/**
 * The configuration of a connection factory. The names are the ones of Pax JMS.
 */
class FactoryConfiguration {

    static final String POOL = "activemq";

    private static final String JNDI_NAME = "osgi.jndi.service.name";
    private static final String POOL_PREFIX = "pool.";
    private static final String JMS_PREFIX = "jms.";

    // the names of pooled-jms, used with Pax JMS
    private static final Map<String, String> POOL_NAMES = Map.of(
            "connectionIdleTimeout", "idleTimeout",
            "connectionCheckInterval", "timeBetweenExpirationCheckMillis",
            "maxSessionsPerConnection", "maximumActiveSessionPerConnection");

    private final String type;
    private final String name;
    private final String pool;
    private final boolean xa;
    private final Map<String, String> poolProperties = new HashMap<>();
    private final Map<String, String> providerProperties = new HashMap<>();
    private final Hashtable<String, Object> serviceProperties = new Hashtable<>();

    FactoryConfiguration(Dictionary<String, ?> configuration) throws ConfigurationException {
        Map<String, String> settings = new HashMap<>();
        for (String original : Collections.list(configuration.keys())) {
            Object value = configuration.get(original);
            // a leading dot hides a property
            boolean hidden = original.startsWith(".");
            String key = hidden ? original.substring(1) : original;
            if (!hidden && !isPassword(key)) {
                serviceProperties.put(key, value);
            }
            if (value.toString().startsWith("ENC(")) {
                throw new ConfigurationException(original, "Encrypted values are not supported, use $[secret:...]");
            }
            settings.put(key, value.toString());
        }

        type = settings.remove(ConnectionFactoryProvider.TYPE);
        if (type == null) {
            throw new ConfigurationException(ConnectionFactoryProvider.TYPE, "The type of the JMS connection factory is required");
        }
        String jndiName = settings.remove(JNDI_NAME);
        String shortName = settings.remove("name");
        name = jndiName != null ? jndiName : shortName;
        if (name != null) {
            serviceProperties.put(JNDI_NAME, name);
        }
        if (settings.containsKey("connectionFactoryType") && !"ConnectionFactory".equals(settings.remove("connectionFactoryType"))) {
            throw new ConfigurationException("connectionFactoryType", "Only ConnectionFactory is supported");
        }
        pool = settings.remove("pool");
        xa = Boolean.parseBoolean(settings.remove("xa"));
        if (xa && pool == null) {
            throw new ConfigurationException("xa", "XA needs a pool");
        }
        if (xa && name == null) {
            throw new ConfigurationException("name", "XA needs a name for the recovery");
        }

        settings.forEach((key, value) -> {
            if (key.startsWith(POOL_PREFIX)) {
                String property = key.substring(POOL_PREFIX.length());
                poolProperties.put(POOL_NAMES.getOrDefault(property, property), value);
            } else if (key.startsWith(JMS_PREFIX)) {
                providerProperties.put(key.substring(JMS_PREFIX.length()), value);
            } else if (!key.contains(".")) {
                providerProperties.put(key, value);
            }
        });
    }

    private static boolean isPassword(String key) {
        return key.toLowerCase().endsWith("password");
    }

    String getType() {
        return type;
    }

    String getName() {
        return name;
    }

    /**
     * @return The name of the pool, or null if there is no pool. There is only one, other names are accepted for old configurations.
     */
    String getPool() {
        return pool;
    }

    boolean isXa() {
        return xa;
    }

    Map<String, String> getPoolProperties() {
        return poolProperties;
    }

    Map<String, String> getProviderProperties() {
        return providerProperties;
    }

    Hashtable<String, Object> getServiceProperties() {
        return serviceProperties;
    }

}
