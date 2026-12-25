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
package org.apache.karaf.itests.jms;

import java.util.ArrayList;
import java.util.List;

import jakarta.jms.Connection;
import jakarta.jms.ConnectionFactory;
import jakarta.jms.Message;
import jakarta.jms.MessageConsumer;
import jakarta.jms.Session;
import jakarta.jms.TextMessage;
import org.apache.activemq.ActiveMQConnectionFactory;
import org.apache.activemq.broker.BrokerService;

/**
 * An embedded ActiveMQ broker.
 */
public class Broker {

    public static final String URL = "vm://karaf-test?create=false";

    private final BrokerService service = new BrokerService();

    public Broker(String directory) throws Exception {
        service.setBrokerName("karaf-test");
        service.setUseJmx(false);
        service.setDataDirectory(directory);
        service.start();
        service.waitUntilStarted();
    }

    public void stop() throws Exception {
        service.stop();
        service.waitUntilStopped();
    }

    public static void send(Object connectionFactory, String text) throws Exception {
        try (Connection connection = ((ConnectionFactory) connectionFactory).createConnection()) {
            Session session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
            session.createProducer(session.createQueue("test")).send(session.createTextMessage(text));
        }
    }

    public static String receive(Object connectionFactory) throws Exception {
        try (Connection connection = ((ConnectionFactory) connectionFactory).createConnection()) {
            connection.start();
            Session session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
            TextMessage message = (TextMessage) session.createConsumer(session.createQueue("test")).receive(5000);
            session.close();
            return message == null ? null : message.getText();
        }
    }

    /**
     * Removes the messages, without the tested connection factory.
     */
    public static List<String> messages() throws Exception {
        List<String> messages = new ArrayList<>();
        try (Connection connection = new ActiveMQConnectionFactory(URL).createConnection()) {
            connection.start();
            Session session = connection.createSession(false, Session.AUTO_ACKNOWLEDGE);
            MessageConsumer consumer = session.createConsumer(session.createQueue("test"));
            for (Message message = consumer.receive(1000); message != null; message = consumer.receive(1000)) {
                messages.add(((TextMessage) message).getText());
            }
        }
        return messages;
    }

}
