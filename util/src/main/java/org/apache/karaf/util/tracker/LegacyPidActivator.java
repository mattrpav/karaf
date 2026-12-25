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
package org.apache.karaf.util.tracker;

import java.util.Collections;
import java.util.Dictionary;
import java.util.HashMap;
import java.util.Hashtable;
import java.util.Map;

import org.osgi.framework.Constants;
import org.osgi.framework.ServiceReference;
import org.osgi.framework.ServiceRegistration;
import org.osgi.service.cm.Configuration;
import org.osgi.service.cm.ConfigurationAdmin;
import org.osgi.service.cm.ManagedService;

/**
 * An activator whose configuration PID has been renamed.
 * <p>
 * The configuration with the legacy PID is used if it exists, as a feature can install a default
 * configuration with the new PID. Only the properties with the given prefix are used, the activator
 * is not restarted if the other ones change.
 */
public abstract class LegacyPidActivator extends BaseActivator implements ManagedService {

    private final String pid;
    private final String legacyPid;
    private final String prefix;

    private ServiceRegistration<ManagedService> legacyRegistration;
    private Map<String, Object> current;

    protected LegacyPidActivator(String pid, String legacyPid, String prefix) {
        this.pid = pid;
        this.legacyPid = legacyPid;
        this.prefix = prefix;
    }

    @Override
    protected void doOpen() throws Exception {
        super.doOpen();
        Dictionary<String, Object> properties = new Hashtable<>();
        properties.put(Constants.SERVICE_PID, legacyPid);
        legacyRegistration = bundleContext.registerService(ManagedService.class, this::updated, properties);
    }

    @Override
    protected void doClose() {
        if (legacyRegistration != null) {
            legacyRegistration.unregister();
        }
        super.doClose();
    }

    /**
     * Called first in {@link #doStart()}.
     *
     * @return The properties with the prefix.
     */
    protected synchronized Map<String, Object> loadConfiguration() throws Exception {
        Map<String, Object> legacy = read(legacyPid);
        if (!legacy.isEmpty()) {
            logger.warn("The configuration {} is deprecated and overrides {}, move its properties there and delete it", legacyPid, pid);
        }
        current = legacy.isEmpty() ? read(pid) : legacy;
        return current;
    }

    @Override
    public synchronized void updated(Dictionary<String, ?> properties) {
        if (current == null) {
            // not started yet, doStart() reads the configuration
            return;
        }
        try {
            Map<String, Object> legacy = read(legacyPid);
            Map<String, Object> updated = legacy.isEmpty() ? read(pid) : legacy;
            if (!updated.equals(current)) {
                super.updated(new Hashtable<>(updated));
            }
        } catch (Exception e) {
            logger.warn("Error reading the configuration {}", pid, e);
        }
    }

    @Override
    protected synchronized Object getConfigurationValue(String key) {
        return current != null ? current.get(key) : null;
    }

    private Map<String, Object> read(String id) throws Exception {
        Map<String, Object> map = new HashMap<>();
        ServiceReference<ConfigurationAdmin> reference = bundleContext.getServiceReference(ConfigurationAdmin.class);
        ConfigurationAdmin configurationAdmin = reference != null ? bundleContext.getService(reference) : null;
        if (configurationAdmin == null) {
            return map;
        }
        try {
            // getConfiguration would create the configuration
            Configuration[] configurations = configurationAdmin.listConfigurations("(" + Constants.SERVICE_PID + "=" + id + ")");
            if (configurations != null) {
                Dictionary<String, Object> properties = configurations[0].getProcessedProperties(null);
                if (properties != null) {
                    for (String key : Collections.list(properties.keys())) {
                        if (key.startsWith(prefix)) {
                            map.put(key, properties.get(key));
                        }
                    }
                }
            }
        } finally {
            bundleContext.ungetService(reference);
        }
        return map;
    }

}
