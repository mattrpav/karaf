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

import java.util.Hashtable;
import java.util.Map;

import org.apache.activemq.jms.pool.PooledConnectionFactory;
import org.junit.Test;
import org.osgi.service.cm.ConfigurationException;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

public class FactoryConfigurationTest {

    @Test
    public void propertiesAreSplit() throws Exception {
        FactoryConfiguration configuration = configuration(Map.of("type", "activemq", "name", "test",
                "osgi.jndi.service.name", "jms/test", "url", "tcp://localhost:61616", "pool", "activemq", "pool.maxConnections", "4",
                "jms.useAsyncSend", "true", "clientID", "client", "service.pid", "pid"));

        assertEquals("activemq", configuration.getType());
        assertEquals("jms/test", configuration.getName());
        assertEquals("activemq", configuration.getPool());
        assertFalse(configuration.isXa());
        assertEquals(Map.of("maxConnections", "4"), configuration.getPoolProperties());
        assertEquals(Map.of("url", "tcp://localhost:61616", "useAsyncSend", "true", "clientID", "client"), configuration.getProviderProperties());
    }

    @Test
    public void passwordIsNotAServiceProperty() throws Exception {
        FactoryConfiguration configuration = configuration(Map.of("type", "activemq", "name", "test", "user", "karaf",
                "password", "secret", "jms.trustStorePassword", "secret", ".url", "tcp://localhost:61616"));

        assertEquals("secret", configuration.getProviderProperties().get("password"));
        assertEquals("secret", configuration.getProviderProperties().get("trustStorePassword"));
        assertEquals("tcp://localhost:61616", configuration.getProviderProperties().get("url"));
        assertEquals(Map.of("type", "activemq", "name", "test", "osgi.jndi.service.name", "test", "user", "karaf"),
                configuration.getServiceProperties());
    }

    @Test
    public void invalidConfigurations() {
        assertThrows(ConfigurationException.class, () -> configuration(Map.of("name", "test")));
        assertThrows(ConfigurationException.class, () -> configuration(Map.of("type", "activemq", "name", "test", "xa", "true")));
        assertThrows(ConfigurationException.class, () -> configuration(Map.of("type", "activemq", "xa", "true", "pool", "activemq")));
        assertThrows(ConfigurationException.class, () -> configuration(Map.of("type", "activemq", "password", "ENC(abc)")));
    }

    @Test
    public void poolPropertiesOfPaxJms() throws Exception {
        PooledConnectionFactory pool = new PooledConnectionFactory();
        Setters.apply(pool, configuration(Map.of("type", "activemq", "pool.maxConnections", "4", "pool.connectionIdleTimeout", "5",
                "pool.connectionCheckInterval", "6", "pool.maxSessionsPerConnection", "7", "pool.blockIfSessionPoolIsFull", "false",
                "pool.unknown", "8")).getPoolProperties());

        assertEquals(4, pool.getMaxConnections());
        assertEquals(5, pool.getIdleTimeout());
        assertEquals(6, pool.getTimeBetweenExpirationCheckMillis());
        assertEquals(7, pool.getMaximumActiveSessionPerConnection());
        assertFalse(pool.isBlockIfSessionPoolIsFull());
    }

    @Test
    public void invalidNumber() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class,
                () -> Setters.apply(new PooledConnectionFactory(), Map.of("maxConnections", "four")));
        assertTrue(e.getMessage(), e.getMessage().contains("maxConnections"));
    }

    private static FactoryConfiguration configuration(Map<String, String> properties) throws ConfigurationException {
        return new FactoryConfiguration(new Hashtable<>(properties));
    }

}
