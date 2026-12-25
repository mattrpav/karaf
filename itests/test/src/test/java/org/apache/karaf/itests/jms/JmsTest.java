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

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.ops4j.pax.exam.junit.PaxExam;
import org.ops4j.pax.exam.spi.reactors.ExamReactorStrategy;
import org.ops4j.pax.exam.spi.reactors.PerMethod;
import org.osgi.service.cm.Configuration;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

@RunWith(PaxExam.class)
@ExamReactorStrategy(PerMethod.class)
public class JmsTest extends JmsTestSupport {

    @Test
    public void commands() throws Exception {
        installActiveMQ();
        installAndAssertFeature("jms");
        Broker broker = new Broker(data());
        try {
            execute("jms:create -t activemq --url " + Broker.URL + " test");
            Object connectionFactory = getOsgiService(CONNECTION_FACTORY, "(name=test)", 30000);
            assertTrue(connectionFactory.getClass().getName(), connectionFactory.getClass().getName().contains("Pooled"));

            execute("jms:send test queue message");
            assertContains("message", execute("jms:browse test queue"));
            assertContains("queue", execute("jms:queues test"));
            assertContains("1", execute("jms:count test queue"));
            execute("jms:move test queue other");
            assertContains("1", execute("jms:consume test other"));

            execute("jms:delete test");
            waitUntilRemoved("(name=test)");
        } finally {
            broker.stop();
        }
    }

    @Test
    public void clientInstalledLater() throws Exception {
        installAndAssertFeature("jms");
        configure("org.apache.karaf.jms", Map.of("name", "test", "type", "activemq", "url", Broker.URL, "password", "secret"));
        Thread.sleep(2000);
        assertNull(reference("(name=test)"));

        installActiveMQ();
        getOsgiService(CONNECTION_FACTORY, "(name=test)", 30000);
        assertFalse(Arrays.asList(reference("(name=test)").getPropertyKeys()).contains("password"));
    }

    @Test
    public void legacyConfiguration() throws Exception {
        installActiveMQ();
        installAndAssertFeature("jms");
        Broker broker = new Broker(data());
        try {
            Configuration configuration = configure("org.ops4j.connectionfactory",
                    Map.of("name", "test", "type", "activemq", "url", Broker.URL, "pool", "pooledjms", "pool.maxConnections", "2"));
            Object connectionFactory = getOsgiService(CONNECTION_FACTORY, "(osgi.jndi.service.name=test)", 30000);
            Broker.send(connectionFactory, "message");
            assertEquals("message", Broker.receive(connectionFactory));
            assertEquals(List.of(), Broker.messages());

            configuration.delete();
            waitUntilRemoved("(name=test)");
        } finally {
            broker.stop();
        }
    }

}
