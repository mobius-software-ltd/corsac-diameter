package com.mobius.software.telco.protocols.diameter.test.capabilities;

import java.net.InetAddress;
import java.util.Arrays;
import java.util.concurrent.ConcurrentHashMap;

import org.apache.log4j.BasicConfigurator;
import org.restcomm.cluster.IDGenerator;
import org.restcomm.cluster.UUIDGenerator;

import com.mobius.software.common.dal.timers.WorkerPool;
import com.mobius.software.telco.protocols.diameter.ApplicationIDs;
import com.mobius.software.telco.protocols.diameter.DiameterStack;
import com.mobius.software.telco.protocols.diameter.exceptions.DiameterException;
import com.mobius.software.telco.protocols.diameter.impl.DiameterStackImpl;
import com.mobius.software.telco.protocols.diameter.primitives.common.VendorSpecificApplicationId;
/*
 * Mobius Software LTD
 * Copyright 2019 - 2023, Mobius Software LTD and individual contributors
 * by the @authors tag.
 *
 * This program is free software: you can redistribute it and/or modify
 * under the terms of the GNU Affero General Public License as
 * published by the Free Software Foundation; either version 3 of
 * the License, or (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU Affero General Public License for more details.
 *
 * You should have received a copy of the GNU Affero General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>
 */

/**
 * One local stack, one SCTP client link per remote stack.
 */
public class NetworkTestBase
{
	protected DiameterStack localStack;
	protected ConcurrentHashMap<String, DiameterStack> remoteStacks = new ConcurrentHashMap<String, DiameterStack>();
	private WorkerPool workerPool;
	protected IDGenerator<?> generator = new UUIDGenerator();
	
	protected Long idleTimeout = 1000L;
	protected Long responseTimeout = 1000L;
	protected Long reconnectTimeout = 1000L;
	
	protected static final String localLinkID = "1";
	
	protected static final String remoteRealm = "mobius-software.com";
	
	protected static final String server1Host = "server.mobius-software.com";
	
	protected static final String node1Address = "127.0.0.1";
	
	protected static final String node1_1 = "Server 1 - Node 1";
	
	protected static final String link1_1_1 = "Server 1 - Node 1 - Link 1";
	
	public void setupRemote(String remoteID, String remoteHost, String address, int serverPort, int clientPort) throws Exception
	{
		BasicConfigurator.resetConfiguration();
		BasicConfigurator.configure();
		
		@SuppressWarnings("unused")
		Class<?> roClazz = com.mobius.software.telco.protocols.diameter.impl.commands.s13.MEIdentityCheckRequestImpl.class;
		
		DiameterStack remoteStack = new DiameterStackImpl(this.getClass().getClassLoader(), generator, getWorkerPool(), 4, remoteHost, "Mobius Diameter", 0L, 10L, idleTimeout, responseTimeout, reconnectTimeout, 0L, 0L);
		remoteStack.getNetworkManager().addLink(localLinkID, InetAddress.getByName(address), clientPort, InetAddress.getByName(address), serverPort, true, true, remoteHost, remoteRealm, "local.mobius-software.com", "mobius-software.com", false);
		remoteStack.getNetworkManager().registerApplication(localLinkID, Arrays.asList(new VendorSpecificApplicationId[] {}), Arrays.asList(new Long[] { Long.valueOf(ApplicationIDs.S13) }), Arrays.asList(new Long[] {}), Package.getPackage("com.mobius.software.telco.protocols.diameter.commands.s13"), Package.getPackage("com.mobius.software.telco.protocols.diameter.impl.commands.s13"));
		remoteStacks.put(remoteID, remoteStack);
		remoteStack.getNetworkManager().startLink(localLinkID);
	}
	
	public void setupLocal() throws Exception
	{
		@SuppressWarnings("unused")
		Class<?> roClazz = com.mobius.software.telco.protocols.diameter.impl.commands.s13.MEIdentityCheckRequestImpl.class;
		
		localStack = new DiameterStackImpl(this.getClass().getClassLoader(), generator, getWorkerPool(), 4, "local.mobius-software.com", "Mobius Diameter", 0L, 10L, idleTimeout, responseTimeout, reconnectTimeout, 0L, 0L);
	}
	
	public void addLocalLink(String linkID, String remoteHost, String address, int serverPort, int clientPort) throws Exception
	{
		localStack.getNetworkManager().addLink(linkID, InetAddress.getByName(address), serverPort, InetAddress.getByName(address), clientPort, false, true, "local.mobius-software.com", "mobius-software.com", remoteHost, remoteRealm, false);
		localStack.getNetworkManager().registerApplication(linkID, Arrays.asList(new VendorSpecificApplicationId[] {}), Arrays.asList(new Long[] { Long.valueOf(ApplicationIDs.S13) }), Arrays.asList(new Long[] {}), Package.getPackage("com.mobius.software.telco.protocols.diameter.commands.s13"), Package.getPackage("com.mobius.software.telco.protocols.diameter.impl.commands.s13"));
		localStack.getNetworkManager().startLink(linkID);
	}
	
	public void setupServer() throws Exception
	{
		setupRemote(node1_1, server1Host, node1Address, 4868, 13868);
	}
	
	public void setupServerS6a() throws Exception
	{
		BasicConfigurator.resetConfiguration();
		BasicConfigurator.configure();
		
		@SuppressWarnings("unused")
		Class<?> roClazz = com.mobius.software.telco.protocols.diameter.impl.commands.s6a.S6aRequestImpl.class;
		
		DiameterStack remoteStack = new DiameterStackImpl(this.getClass().getClassLoader(), generator, getWorkerPool(), 4, server1Host, "Mobius Diameter", 0L, 10L, idleTimeout, responseTimeout, reconnectTimeout, 0L, 0L);
		remoteStack.getNetworkManager().addLink(localLinkID, InetAddress.getByName(node1Address), 13868, InetAddress.getByName(node1Address), 4868, true, true, server1Host, remoteRealm, "local.mobius-software.com", "mobius-software.com", false);
		remoteStack.getNetworkManager().registerApplication(localLinkID, Arrays.asList(new VendorSpecificApplicationId[] {}), Arrays.asList(new Long[] { Long.valueOf(ApplicationIDs.S6A) }), Arrays.asList(new Long[] {}), Package.getPackage("com.mobius.software.telco.protocols.diameter.commands.s6a"), Package.getPackage("com.mobius.software.telco.protocols.diameter.impl.commands.s6a"));
		remoteStacks.put(node1_1, remoteStack);
		remoteStack.getNetworkManager().startLink(localLinkID);
	}
	
	public void addServerLink() throws Exception
	{
		addLocalLink(link1_1_1, server1Host, node1Address, 4868, 13868);
	}
	
	private WorkerPool getWorkerPool()
	{
		if(workerPool==null)
		{
			workerPool = new WorkerPool("Diameter");
			workerPool.start(4);
		}
		
		return workerPool;
	}
	
	public void stopRemote(String remoteID)
	{
		DiameterStack remoteStack = remoteStacks.remove(remoteID);
		if(remoteStack!=null)
			remoteStack.stop();
	}
	
	public void stopRemote() throws Exception
	{
		for(String remoteID : remoteStacks.keySet())
			stopRemote(remoteID);
	}
	
	public void stopLocal() throws DiameterException
	{
		if(localStack!=null)
		{
			localStack.stop();
			localStack = null;
		}
	}
}
