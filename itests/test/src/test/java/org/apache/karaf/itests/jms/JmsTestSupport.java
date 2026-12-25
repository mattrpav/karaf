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

import java.util.Hashtable;
import java.util.Map;

import org.apache.karaf.itests.BaseTest;
import org.apache.karaf.jaas.boot.principal.RolePrincipal;
import org.osgi.framework.ServiceReference;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;

import static org.junit.Assert.assertNull;

public abstract class JmsTestSupport extends BaseTest {

    protected static final String CONNECTION_FACTORY = "jakarta.jms.ConnectionFactory";

    // The activemq-client feature of ActiveMQ 6.4.0 can't be resolved with Java 21, because of the manifests in META-INF/versions
    protected void installActiveMQ() throws Exception {
        installAndAssertFeature("wrap");
        installAndAssertFeature("transaction-api");
        installBundle("mvn:jakarta.jms/jakarta.jms-api/3.1.0", true);
        installBundle("mvn:jakarta.annotation/jakarta.annotation-api/3.0.0", true);
        installBundle("mvn:jakarta.resource/jakarta.resource-api/2.1.0", true);
        installBundle("mvn:org.apache.commons/commons-pool2/2.13.1", true);
        installBundle("wrap:mvn:org.apache.activemq/activemq-osgi/" + System.getProperty("activemq.version")
                + "$overwrite=merge&Multi-Release=false", true);
    }

    protected String execute(String command) {
        return executeCommand(command, new RolePrincipal("admin"), new RolePrincipal("manager"), new RolePrincipal("viewer"));
    }

    protected static String data() {
        return System.getProperty("karaf.data") + "/broker";
    }

    protected Configuration configure(String factoryPid, Map<String, String> properties) throws Exception {
        Configuration configuration = getOsgiService(ConfigurationAdmin.class).createFactoryConfiguration(factoryPid, null);
        configuration.update(new Hashtable<>(properties));
        return configuration;
    }

    protected ServiceReference<?> reference(String filter) throws Exception {
        ServiceReference<?>[] references = bundleContext.getAllServiceReferences(CONNECTION_FACTORY, filter);
        return references == null ? null : references[0];
    }

    protected void waitUntilRemoved(String filter) throws Exception {
        for (int i = 0; i < 60 && reference(filter) != null; i++) {
            Thread.sleep(500);
        }
        assertNull(reference(filter));
    }

}
