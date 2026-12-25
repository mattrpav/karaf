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

import java.util.ArrayList;
import java.util.Hashtable;
import java.util.List;

import org.apache.karaf.jms.ConnectionFactoryProvider;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.BundleEvent;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.namespace.PackageNamespace;
import org.osgi.framework.wiring.BundleRevision;
import org.osgi.util.tracker.BundleTracker;

/**
 * Registers a provider for each bundle with the ActiveMQ or the Artemis client.
 */
public class ClientTracker extends BundleTracker<List<ServiceRegistration<ConnectionFactoryProvider>>> {

    public ClientTracker(BundleContext context) {
        super(context, Bundle.RESOLVED | Bundle.STARTING | Bundle.ACTIVE | Bundle.STOPPING, null);
    }

    @Override
    public List<ServiceRegistration<ConnectionFactoryProvider>> addingBundle(Bundle bundle, BundleEvent event) {
        List<ServiceRegistration<ConnectionFactoryProvider>> registrations = new ArrayList<>();
        for (ClientProvider.Client client : ClientProvider.Client.values()) {
            if (exports(bundle, client.packageName)) {
                Hashtable<String, Object> properties = new Hashtable<>();
                properties.put(ConnectionFactoryProvider.TYPE, client.type);
                registrations.add(context.registerService(ConnectionFactoryProvider.class, new ClientProvider(client, bundle), properties));
            }
        }
        return registrations.isEmpty() ? null : registrations;
    }

    private static boolean exports(Bundle bundle, String packageName) {
        BundleRevision revision = bundle.adapt(BundleRevision.class);
        return revision != null && revision.getDeclaredCapabilities(PackageNamespace.PACKAGE_NAMESPACE).stream()
                .anyMatch(capability -> packageName.equals(capability.getAttributes().get(PackageNamespace.PACKAGE_NAMESPACE)));
    }

    @Override
    public void removedBundle(Bundle bundle, BundleEvent event, List<ServiceRegistration<ConnectionFactoryProvider>> registrations) {
        registrations.forEach(ServiceRegistration::unregister);
    }

}
