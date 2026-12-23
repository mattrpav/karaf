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

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import jakarta.jms.Connection;
import jakarta.jms.JMSException;
import org.apache.activemq.jms.pool.PooledConnection;

class ActiveMQDestinationSourceFactory implements DestinationSource.Factory {

    @Override
    public DestinationSource create(Connection connection) {
        try {
            // not checked with the version of the provider, it is not available with the OSGi bundle of ActiveMQ
            Method getDestinationSource = client(connection).getClass().getMethod("getDestinationSource");
            return type -> getNames(connection, getDestinationSource, type);
        } catch (Exception e) {
            // not ActiveMQ
            return null;
        }
    }

    private static Connection client(Connection connection) throws JMSException {
        return connection instanceof PooledConnection ? ((PooledConnection) connection).getConnection() : connection;
    }

    private List<String> getNames(Connection connection, Method getDestinationSource, DestinationSource.DestinationType type) {
        try {
            // Start the connection so advisory message consumers can receive
            connection.start();

            Object destSource = getDestinationSource.invoke(client(connection));

            String methodName = type == DestinationSource.DestinationType.Queue ? "getQueues" : "getTopics";
            Method getter = destSource.getClass().getMethod(methodName);

            // Poll for advisory messages to be processed (up to 5 seconds)
            Set<?> destinations = Collections.emptySet();
            for (int i = 0; i < 25; i++) {
                Thread.sleep(200);
                destinations = (Set<?>) getter.invoke(destSource);
                if (!destinations.isEmpty()) {
                    break;
                }
            }

            // Use reflection to get names since ActiveMQ destinations implement
            // javax.jms.Queue/Topic, not jakarta.jms.Queue/Topic
            String nameMethod = type == DestinationSource.DestinationType.Queue ? "getQueueName" : "getTopicName";
            List<String> names = new ArrayList<>();
            for (Object dest : destinations) {
                Method getName = dest.getClass().getMethod(nameMethod);
                names.add((String) getName.invoke(dest));
            }

            // Stop the destination source listener
            Method stop = destSource.getClass().getMethod("stop");
            stop.invoke(destSource);

            return names;
        } catch (Exception e) {
            // Ignore
        }
        return Collections.emptyList();
    }

}
