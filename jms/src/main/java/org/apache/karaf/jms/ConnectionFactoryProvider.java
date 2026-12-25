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
package org.apache.karaf.jms;

import java.util.Map;

import jakarta.jms.ConnectionFactory;
import jakarta.jms.XAConnectionFactory;

/**
 * Creates the connection factories of a JMS client. Registered as a service with the {@link #TYPE} property,
 * which matches the type of the connection factory configurations.
 */
public interface ConnectionFactoryProvider {

    String TYPE = "type";
    String URL = "url";
    String USER = "user";
    String PASSWORD = "password";

    /**
     * Create a connection factory.
     *
     * @param properties The URL, the credentials, and the properties of the connection factory without the "jms." prefix.
     * @return The connection factory.
     * @throws Exception If the connection factory can't be created.
     */
    ConnectionFactory createConnectionFactory(Map<String, String> properties) throws Exception;

    /**
     * Create an XA connection factory. Its sessions have to work outside of a transaction as well.
     *
     * @param properties The URL, the credentials, and the properties of the connection factory without the "jms." prefix.
     * @return The XA connection factory.
     * @throws Exception If the connection factory can't be created.
     */
    XAConnectionFactory createXAConnectionFactory(Map<String, String> properties) throws Exception;

}
