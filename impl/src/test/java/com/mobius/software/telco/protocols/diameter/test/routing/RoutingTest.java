package com.mobius.software.telco.protocols.diameter.test.routing;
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

import static org.junit.Assert.assertEquals;

import java.util.Collections;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.junit.Test;

import com.mobius.software.telco.protocols.diameter.ApplicationIDs;
import com.mobius.software.telco.protocols.diameter.AsyncCallback;
import com.mobius.software.telco.protocols.diameter.DiameterSession;
import com.mobius.software.telco.protocols.diameter.PeerStateEnum;
import com.mobius.software.telco.protocols.diameter.ResultCodes;
import com.mobius.software.telco.protocols.diameter.app.ClientAuthSessionStateless;
import com.mobius.software.telco.protocols.diameter.app.ServerAuthSessionStateless;
import com.mobius.software.telco.protocols.diameter.app.s13.ClientListener;
import com.mobius.software.telco.protocols.diameter.app.s13.S13ClientSession;
import com.mobius.software.telco.protocols.diameter.app.s13.ServerListener;
import com.mobius.software.telco.protocols.diameter.commands.DiameterRequest;
import com.mobius.software.telco.protocols.diameter.commands.s13.MEIdentityCheckAnswer;
import com.mobius.software.telco.protocols.diameter.commands.s13.MEIdentityCheckRequest;
import com.mobius.software.telco.protocols.diameter.exceptions.DiameterException;
import com.mobius.software.telco.protocols.diameter.impl.app.s13.S13ProviderImpl;

/**
 * RoundRobinEnabled (default true) and FallbackToRealmOnUnknownHost (default false).
 * Servers 1, 2 and 3 in one realm; link ids sort 1, 2, 3, links are added and hash in another order.
 */
public class RoutingTest extends NetworkTestBase
{
	private static final Logger logger = LogManager.getLogger(RoutingTest.class);
	
	private static final long requestsCount = 6L;
	
	private ConcurrentHashMap<String, AtomicLong> requestsReceived = new ConcurrentHashMap<String, AtomicLong>();
	private ConcurrentHashMap<String, Set<String>> destinationHostsReceived = new ConcurrentHashMap<String, Set<String>>();
	private ConcurrentHashMap<String, AtomicLong> answersReceived = new ConcurrentHashMap<String, AtomicLong>();
	private AtomicLong unknownPeerErrors = new AtomicLong(0L);
	private AtomicLong otherErrors = new AtomicLong(0L);
	private AtomicLong timeoutsReceived = new AtomicLong(0L);
	
	/** Realm only, round robin on, fallback off: spread over servers 1, 2 and 3. */
	@Test
	public void testRealmRoundRobinOnFallbackOff() throws Exception
	{
		super.setupLocal();
		super.setupServers();
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link2_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link3_1_1).getPeerState(),PeerStateEnum.OPEN);
		
		setupListeners();
		
		sendRequests(null, remoteRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		super.stopLocal();
		super.stopRemote();
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertServed(2, 2, 2);
	}
	
	/** Realm only, round robin off, fallback off: all to server 1, the lowest link id. */
	@Test
	public void testRealmRoundRobinOffFallbackOff() throws Exception
	{
		super.setupLocal();
		localStack.getNetworkManager().setRoundRobinEnabled(false);
		super.setupServers();
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link2_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link3_1_1).getPeerState(),PeerStateEnum.OPEN);
		
		setupListeners();
		
		sendRequests(null, remoteRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		super.stopLocal();
		super.stopRemote();
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertServed(6, 0, 0);
	}
	
	/** Realm only, round robin on, fallback off: 1 down to 2 and 3, 2 down to 3, 1 back to 1 and 3. */
	@Test
	public void testRealmFailoverRoundRobinOnFallbackOff() throws Exception
	{
		super.setupLocal();
		super.setupServers();
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link2_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link3_1_1).getPeerState(),PeerStateEnum.OPEN);
		
		setupListeners();
		
		// server 1 down
		takeDown(node1_1, link1_1_1);
		sendRequests(null, remoteRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		assertServed(0, 4, 2);
		
		// servers 1 and 2 down
		resetCounters();
		takeDown(node2_1, link2_1_1);
		sendRequests(null, remoteRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		assertServed(0, 0, 6);
		
		// server 1 back, its link reconnects
		resetCounters();
		super.setupRemote(node1_1, server1Host, node1Address, 4871, 13871);
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.OPEN);
		setupServerListener(node1_1);
		sendRequests(null, remoteRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		super.stopLocal();
		super.stopRemote();
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertServed(2, 0, 4);
	}
	
	/** Realm only, round robin off, fallback off: 1 down to 2, 2 down to 3, 1 back to 1. */
	@Test
	public void testRealmFailoverRoundRobinOffFallbackOff() throws Exception
	{
		super.setupLocal();
		localStack.getNetworkManager().setRoundRobinEnabled(false);
		super.setupServers();
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link2_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link3_1_1).getPeerState(),PeerStateEnum.OPEN);
		
		setupListeners();
		
		// server 1 down
		takeDown(node1_1, link1_1_1);
		sendRequests(null, remoteRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		assertServed(0, 6, 0);
		
		// servers 1 and 2 down
		resetCounters();
		takeDown(node2_1, link2_1_1);
		sendRequests(null, remoteRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		assertServed(0, 0, 6);
		
		// server 1 back, its link reconnects
		resetCounters();
		super.setupRemote(node1_1, server1Host, node1Address, 4871, 13871);
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.OPEN);
		setupServerListener(node1_1);
		sendRequests(null, remoteRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		super.stopLocal();
		super.stopRemote();
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertServed(6, 0, 0);
	}
	
	/** Unknown host, round robin on, fallback off: fails, even in a known realm. */
	@Test
	public void testUnknownHostRoundRobinOnFallbackOff() throws Exception
	{
		super.setupLocal();
		super.setupServers();
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link2_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link3_1_1).getPeerState(),PeerStateEnum.OPEN);
		
		setupListeners();
		
		sendRequests(server4Host, remoteRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		super.stopLocal();
		super.stopRemote();
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertUnknownPeerErrors();
	}
	
	/** Unknown host, round robin on, fallback on: spread over the realm, 1 down to 2 and 3, Destination-Host kept. */
	@Test
	public void testUnknownHostRoundRobinOnFallbackOn() throws Exception
	{
		super.setupLocal();
		localStack.getNetworkManager().setFallbackToRealmOnUnknownHost(true);
		super.setupServers();
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link2_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link3_1_1).getPeerState(),PeerStateEnum.OPEN);
		
		setupListeners();
		
		sendRequests(server4Host, remoteRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		assertServed(2, 2, 2);
		assertEquals(destinationHostsReceived.get(node1_1), Collections.singleton(server4Host));
		assertEquals(destinationHostsReceived.get(node2_1), Collections.singleton(server4Host));
		assertEquals(destinationHostsReceived.get(node3_1), Collections.singleton(server4Host));
		
		// server 1 down
		resetCounters();
		takeDown(node1_1, link1_1_1);
		sendRequests(server4Host, remoteRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		super.stopLocal();
		super.stopRemote();
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertServed(0, 4, 2);
	}
	
	/** Unknown host, round robin off, fallback on: to server 1, 1 down to 2, Destination-Host kept. */
	@Test
	public void testUnknownHostRoundRobinOffFallbackOn() throws Exception
	{
		super.setupLocal();
		localStack.getNetworkManager().setRoundRobinEnabled(false);
		localStack.getNetworkManager().setFallbackToRealmOnUnknownHost(true);
		super.setupServers();
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link2_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link3_1_1).getPeerState(),PeerStateEnum.OPEN);
		
		setupListeners();
		
		sendRequests(server4Host, remoteRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		assertServed(6, 0, 0);
		assertEquals(destinationHostsReceived.get(node1_1), Collections.singleton(server4Host));
		
		// server 1 down
		resetCounters();
		takeDown(node1_1, link1_1_1);
		sendRequests(server4Host, remoteRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		super.stopLocal();
		super.stopRemote();
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertServed(0, 6, 0);
	}
	
	/** Known host, round robin on, fallback on: only to its own link. */
	@Test
	public void testKnownHostRoundRobinOnFallbackOn() throws Exception
	{
		super.setupLocal();
		localStack.getNetworkManager().setFallbackToRealmOnUnknownHost(true);
		super.setupServers();
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link2_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link3_1_1).getPeerState(),PeerStateEnum.OPEN);
		
		setupListeners();
		
		sendRequests(server2Host, remoteRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		super.stopLocal();
		super.stopRemote();
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertServed(0, 6, 0);
	}
	
	/** Known host with its links down, round robin on, fallback on: fails. */
	@Test
	public void testKnownHostDownRoundRobinOnFallbackOn() throws Exception
	{
		super.setupLocal();
		localStack.getNetworkManager().setFallbackToRealmOnUnknownHost(true);
		super.setupServers();
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link2_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link3_1_1).getPeerState(),PeerStateEnum.OPEN);
		
		setupListeners();
		takeDown(node1_1, link1_1_1);
		
		sendRequests(server1Host, remoteRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		super.stopLocal();
		super.stopRemote();
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertUnknownPeerErrors();
	}
	
	/** Host with its last link removed, round robin on, fallback on: spread over servers 2 and 3. */
	@Test
	public void testRemovedHostRoundRobinOnFallbackOn() throws Exception
	{
		super.setupLocal();
		localStack.getNetworkManager().setFallbackToRealmOnUnknownHost(true);
		super.setupServers();
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link2_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link3_1_1).getPeerState(),PeerStateEnum.OPEN);
		
		setupListeners();
		localStack.getNetworkManager().removeLink(link1_1_1);
		
		sendRequests(server1Host, remoteRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		super.stopLocal();
		super.stopRemote();
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertServed(0, 3, 3);
	}
	
	/** Unknown realm, round robin on, fallback on: fails. */
	@Test
	public void testUnknownRealmRoundRobinOnFallbackOn() throws Exception
	{
		super.setupLocal();
		localStack.getNetworkManager().setFallbackToRealmOnUnknownHost(true);
		super.setupServers();
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link2_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link3_1_1).getPeerState(),PeerStateEnum.OPEN);
		
		setupListeners();
		
		sendRequests(server1Host, otherRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		super.stopLocal();
		super.stopRemote();
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertUnknownPeerErrors();
	}
	
	/** Server 1 over two nodes, round robin on, fallback off: spread over both. */
	@Test
	public void testServer1NodesRoundRobinOnFallbackOff() throws Exception
	{
		super.setupLocal();
		super.setupServer1Nodes();
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link1_2_1).getPeerState(),PeerStateEnum.OPEN);
		
		setupListeners();
		
		sendRequests(server1Host, remoteRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		super.stopLocal();
		super.stopRemote();
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertServedServer1(3, 3);
	}
	
	/** Server 1 over two nodes, round robin off, fallback off: the lower link id takes all. */
	@Test
	public void testServer1NodesRoundRobinOffFallbackOff() throws Exception
	{
		super.setupLocal();
		localStack.getNetworkManager().setRoundRobinEnabled(false);
		super.setupServer1Nodes();
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(link1_1_1).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(localStack.getNetworkManager().getLink(link1_2_1).getPeerState(),PeerStateEnum.OPEN);
		
		setupListeners();
		
		sendRequests(server1Host, remoteRealm);
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		super.stopLocal();
		super.stopRemote();
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertServedServer1(6, 0);
	}
	
	/** S13 listeners: every remote stack answers DIAMETER_SUCCESS, the local stack counts per link */
	private void setupListeners()
	{
		for(String remoteID : remoteStacks.keySet())
			setupServerListener(remoteID);
		
		S13ProviderImpl provider = (S13ProviderImpl)localStack.getProvider(Long.valueOf(ApplicationIDs.S13), Package.getPackage("com.mobius.software.telco.protocols.diameter.commands.s13"));
		provider.setClientListener(generator.generateID(), new ClientListener()
		{
			@Override
			public void onTimeout(DiameterRequest request, DiameterSession session)
			{
				timeoutsReceived.incrementAndGet();
			}
			
			@Override
			public void onIdleTimeout(DiameterSession session)
			{
				timeoutsReceived.incrementAndGet();
			}
			
			@Override
			public void onInitialAnswer(MEIdentityCheckAnswer answer, ClientAuthSessionStateless<MEIdentityCheckRequest> session, String linkID, AsyncCallback callback)
			{
				if(answer.getResultCode()!=null && answer.getResultCode()==ResultCodes.DIAMETER_SUCCESS)
					counter(answersReceived, linkID).incrementAndGet();
			}
		});
	}
	
	private void setupServerListener(final String remoteID)
	{
		final S13ProviderImpl provider = (S13ProviderImpl)remoteStacks.get(remoteID).getProvider(Long.valueOf(ApplicationIDs.S13), Package.getPackage("com.mobius.software.telco.protocols.diameter.commands.s13"));
		// the remote host, as its link has it
		final String remoteHost = remoteStacks.get(remoteID).getNetworkManager().getLink(localLinkID).getLocalHost();
		provider.setServerListener(generator.generateID(), new ServerListener()
		{
			@Override
			public void onTimeout(DiameterRequest request, DiameterSession session)
			{
				timeoutsReceived.incrementAndGet();
			}
			
			@Override
			public void onIdleTimeout(DiameterSession session)
			{
				timeoutsReceived.incrementAndGet();
			}
			
			@Override
			public void onInitialRequest(MEIdentityCheckRequest request, ServerAuthSessionStateless<MEIdentityCheckAnswer> session, String linkID, AsyncCallback callback)
			{
				counter(requestsReceived, remoteID).incrementAndGet();
				Set<String> hosts = destinationHostsReceived.get(remoteID);
				if(hosts==null)
				{
					destinationHostsReceived.putIfAbsent(remoteID, ConcurrentHashMap.<String>newKeySet());
					hosts = destinationHostsReceived.get(remoteID);
				}
				
				hosts.add(String.valueOf(request.getDestinationHost()));
				try
				{
					MEIdentityCheckAnswer answer = provider.getMessageFactory().createMEIdentityCheckAnswer(remoteHost, remoteRealm, request.getHopByHopIdentifier(), request.getEndToEndIdentifier(), ResultCodes.DIAMETER_SUCCESS, request.getSessionId());
					session.sendInitialAnswer(answer, new AsyncCallback()
					{
						@Override
						public void onSuccess()
						{
						}
						
						@Override
						public void onError(DiameterException ex)
						{
							logger.error("Routing remote " + remoteID + ": could not send ECA:" + ex.getMessage(), ex);
						}
					});
				}
				catch(DiameterException ex)
				{
					logger.error("Routing remote " + remoteID + ": could not create ECA:" + ex.getMessage(), ex);
				}
			}
		});
	}
	
	/** requestsCount S13 ECRs routed by the local stack, destinationHost may be null */
	private void sendRequests(String destinationHost, String destinationRealm) throws Exception
	{
		S13ProviderImpl provider = (S13ProviderImpl)localStack.getProvider(Long.valueOf(ApplicationIDs.S13), Package.getPackage("com.mobius.software.telco.protocols.diameter.commands.s13"));
		for(int i=0;i<requestsCount;i++)
		{
			MEIdentityCheckRequest request = provider.getMessageFactory().createMEIdentityCheckRequest("local.mobius-software.com", "mobius-software.com", destinationHost, destinationRealm);
			S13ClientSession session = (S13ClientSession)provider.getSessionFactory().createClientSession(request);
			session.sendInitialRequest(request, new AsyncCallback()
			{
				@Override
				public void onSuccess()
				{
				}
				
				@Override
				public void onError(DiameterException ex)
				{
					if(ex.getErrorCode()!=null && ex.getErrorCode()==ResultCodes.DIAMETER_UNKNOWN_PEER)
						unknownPeerErrors.incrementAndGet();
					else
						otherErrors.incrementAndGet();
				}
			});
		}
	}
	
	/** the whole remote stack goes away */
	private void takeDown(String remoteID, String linkID)
	{
		super.stopRemote(remoteID);
		
		try
		{
			Thread.sleep(reconnectTimeout * 2 + 500);
		}
		catch(InterruptedException ex)
		{
			
		}
		assertEquals(localStack.getNetworkManager().getLink(linkID).getPeerState(),PeerStateEnum.IDLE);
	}
	
	private void resetCounters()
	{
		requestsReceived.clear();
		destinationHostsReceived.clear();
		answersReceived.clear();
		unknownPeerErrors.set(0L);
		otherErrors.set(0L);
		timeoutsReceived.set(0L);
	}
	
	/** requests per server 1, 2, 3, answers back on their links */
	private void assertServed(long server1, long server2, long server3)
	{
		assertEquals(unknownPeerErrors.get() + otherErrors.get(), 0L);
		assertEquals(timeoutsReceived.get(), 0L);
		assertEquals(counter(requestsReceived, node1_1).get(), server1);
		assertEquals(counter(requestsReceived, node2_1).get(), server2);
		assertEquals(counter(requestsReceived, node3_1).get(), server3);
		assertEquals(counter(answersReceived, link1_1_1).get(), server1);
		assertEquals(counter(answersReceived, link2_1_1).get(), server2);
		assertEquals(counter(answersReceived, link3_1_1).get(), server3);
	}
	
	/** requests per server 1 node, answers back on the same link */
	private void assertServedServer1(long node1, long node2)
	{
		assertEquals(unknownPeerErrors.get() + otherErrors.get(), 0L);
		assertEquals(timeoutsReceived.get(), 0L);
		assertEquals(counter(requestsReceived, node1_1).get(), node1);
		assertEquals(counter(requestsReceived, node1_2).get(), node2);
		assertEquals(counter(answersReceived, link1_1_1).get(), node1);
		assertEquals(counter(answersReceived, link1_2_1).get(), node2);
	}
	
	/** all refused locally, none reached a remote stack */
	private void assertUnknownPeerErrors()
	{
		assertEquals(unknownPeerErrors.get(), requestsCount);
		assertEquals(otherErrors.get(), 0L);
		for(AtomicLong currCounter : requestsReceived.values())
			assertEquals(currCounter.get(), 0L);
	}
	
	private static AtomicLong counter(ConcurrentHashMap<String, AtomicLong> counters, String key)
	{
		AtomicLong counter = counters.get(key);
		if(counter==null)
		{
			counters.putIfAbsent(key, new AtomicLong(0L));
			counter = counters.get(key);
		}
		
		return counter;
	}
}
