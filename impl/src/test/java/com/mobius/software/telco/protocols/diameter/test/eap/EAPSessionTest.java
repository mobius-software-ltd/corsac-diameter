package com.mobius.software.telco.protocols.diameter.test.eap;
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

import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicReference;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import org.junit.Test;

import com.mobius.software.telco.protocols.diameter.ApplicationIDs;
import com.mobius.software.telco.protocols.diameter.AsyncCallback;
import com.mobius.software.telco.protocols.diameter.CommandCodes;
import com.mobius.software.telco.protocols.diameter.DiameterSession;
import com.mobius.software.telco.protocols.diameter.NetworkListener;
import com.mobius.software.telco.protocols.diameter.PeerStateEnum;
import com.mobius.software.telco.protocols.diameter.ResultCodes;
import com.mobius.software.telco.protocols.diameter.app.ClientAuthSession;
import com.mobius.software.telco.protocols.diameter.app.ServerAuthSession;
import com.mobius.software.telco.protocols.diameter.app.eap.ClientListener;
import com.mobius.software.telco.protocols.diameter.app.eap.EAPAuthClientSession;
import com.mobius.software.telco.protocols.diameter.app.eap.ServerListener;
import com.mobius.software.telco.protocols.diameter.commands.DiameterMessage;
import com.mobius.software.telco.protocols.diameter.commands.DiameterRequest;
import com.mobius.software.telco.protocols.diameter.commands.commons.AbortSessionAnswer;
import com.mobius.software.telco.protocols.diameter.commands.commons.AbortSessionRequest;
import com.mobius.software.telco.protocols.diameter.commands.commons.ReAuthAnswer;
import com.mobius.software.telco.protocols.diameter.commands.commons.ReAuthRequest;
import com.mobius.software.telco.protocols.diameter.commands.commons.SessionTerminationAnswer;
import com.mobius.software.telco.protocols.diameter.commands.commons.SessionTerminationRequest;
import com.mobius.software.telco.protocols.diameter.commands.eap.EAPAnswer;
import com.mobius.software.telco.protocols.diameter.commands.eap.EAPRequest;
import com.mobius.software.telco.protocols.diameter.exceptions.DiameterException;
import com.mobius.software.telco.protocols.diameter.impl.app.eap.EAPProviderImpl;
import com.mobius.software.telco.protocols.diameter.impl.commands.eap.EAPRequestImpl;
import com.mobius.software.telco.protocols.diameter.primitives.common.AuthRequestTypeEnum;
import com.mobius.software.telco.protocols.diameter.primitives.common.TerminationCauseEnum;

import io.netty.buffer.Unpooled;

/**
 * EAP STR and ASR with their answers carry header Application-ID 5.
 */
public class EAPSessionTest extends NetworkTestBase
{
	private static final Logger logger = LogManager.getLogger(EAPSessionTest.class);
	
	private static final int serverPort = 4868;
	private static final int clientPort = 13868;
	// the client links to the relay, the relay links to the server
	// need that for some asserts and one test
	private static final int relayPort = 4869;
	private static final int relayClientPort = 13869;
	
	private static final Long eapApplicationId = Long.valueOf(ApplicationIDs.EAP);
	
	private ServerSocket relaySocket;
	// the relay sends STR with header 0, as a peer without the fix
	// needed to test double error send issue
	private boolean zeroStrHeader = false;
	private ConcurrentHashMap<String, List<Long>> headersSeen = new ConcurrentHashMap<String, List<Long>>();
	
	private AtomicReference<ClientAuthSession<EAPRequest, ReAuthAnswer, AbortSessionAnswer, SessionTerminationRequest>> clientSession = new AtomicReference<ClientAuthSession<EAPRequest, ReAuthAnswer, AbortSessionAnswer, SessionTerminationRequest>>();
	private AtomicReference<ServerAuthSession<EAPAnswer, ReAuthRequest, AbortSessionRequest, SessionTerminationAnswer>> serverSession = new AtomicReference<ServerAuthSession<EAPAnswer, ReAuthRequest, AbortSessionRequest, SessionTerminationAnswer>>();
	
	private AtomicLong derReceived = new AtomicLong(0L);
	private AtomicLong multiRoundDeaReceived = new AtomicLong(0L);
	private AtomicLong successDeaReceived = new AtomicLong(0L);
	private AtomicLong strReceived = new AtomicLong(0L);
	private AtomicLong asrReceived = new AtomicLong(0L);
	private AtomicLong successAsaReceived = new AtomicLong(0L);
	private AtomicLong successStaReceived = new AtomicLong(0L);
	private ConcurrentHashMap<Long, AtomicLong> linkStaReceived = new ConcurrentHashMap<Long, AtomicLong>();
	private AtomicLong errorsReceived = new AtomicLong(0L);
	private AtomicLong timeoutsReceived = new AtomicLong(0L);
	
	/** Client opens a session and terminates it: STR gets STA 2001. */
	@Test
	public void testSessionTermination() throws Exception
	{
		startRelay();
		super.setupRemote(serverPort, relayClientPort);
		super.setupLocal(relayPort, clientPort);
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(localLinkID).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(serverStack.getNetworkManager().getLink(localLinkID).getPeerState(),PeerStateEnum.OPEN);
		
		setupListeners();
		
		openSession();
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		EAPProviderImpl provider = (EAPProviderImpl)localStack.getProvider(eapApplicationId, Package.getPackage("com.mobius.software.telco.protocols.diameter.commands.eap"));
		SessionTerminationRequest request = provider.getMessageFactory().createSessionTerminationRequest("local.mobius-software.com", remoteRealm, null, remoteRealm, clientSession.get().getID(), TerminationCauseEnum.DIAMETER_LOGOUT);
		clientSession.get().sendSessionTerminationRequest(request, errorCallback("STR"));
		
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
		
		stopRelay();
		
		assertSessionOpened();
		assertEquals(strReceived.get(), 1L);
		assertEquals(successStaReceived.get(), 1L);
		assertEquals(counter(linkStaReceived, ResultCodes.DIAMETER_SUCCESS).get(), 1L);
		assertEquals(totalLinkSta(), 1L);
		assertEquals(headers("STR"), Arrays.asList(eapApplicationId));
		assertEquals(headers("STA"), Arrays.asList(eapApplicationId));
		assertEquals(headers("ASR"), Collections.<Long>emptyList());
		assertEquals(errorsReceived.get(), 0L);
		assertEquals(timeoutsReceived.get(), 0L);
	}
	
	/** Server aborts the session: ASA 2001, the client's STR then gets STA 5002. */
	@Test
	public void testAbortSession() throws Exception
	{
		startRelay();
		super.setupRemote(serverPort, relayClientPort);
		super.setupLocal(relayPort, clientPort);
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(localLinkID).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(serverStack.getNetworkManager().getLink(localLinkID).getPeerState(),PeerStateEnum.OPEN);
		
		setupListeners();
		
		openSession();
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		EAPProviderImpl serverProvider = (EAPProviderImpl)serverStack.getProvider(eapApplicationId, Package.getPackage("com.mobius.software.telco.protocols.diameter.commands.eap"));
		AbortSessionRequest abortRequest = serverProvider.getMessageFactory().createAbortSessionRequest(server1Host, remoteRealm, "local.mobius-software.com", remoteRealm, serverSession.get().getID());
		serverSession.get().sendAbortSessionRequest(abortRequest, errorCallback("ASR"));
		
		try
		{
			Thread.sleep(responseTimeout);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		sendTerminationRequest(clientSession.get().getID());
		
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
		
		stopRelay();
		
		assertSessionOpened();
		assertEquals(asrReceived.get(), 1L);
		assertEquals(successAsaReceived.get(), 1L);
		assertEquals(strReceived.get(), 0L);
		assertEquals(counter(linkStaReceived, ResultCodes.DIAMETER_UNKNOWN_SESSION_ID).get(), 1L);
		assertEquals(totalLinkSta(), 1L);
		assertEquals(headers("ASR"), Arrays.asList(eapApplicationId));
		assertEquals(headers("ASA"), Arrays.asList(eapApplicationId));
		assertEquals(headers("STR"), Arrays.asList(eapApplicationId));
		assertEquals(headers("STA"), Arrays.asList(eapApplicationId));
		assertEquals(errorsReceived.get(), 0L);
		assertEquals(timeoutsReceived.get(), 0L);
	}
	
	/** STR for a session the server never saw: STA 5002. */
	@Test
	public void testUnknownSessionTermination() throws Exception
	{
		startRelay();
		super.setupRemote(serverPort, relayClientPort);
		super.setupLocal(relayPort, clientPort);
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(localLinkID).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(serverStack.getNetworkManager().getLink(localLinkID).getPeerState(),PeerStateEnum.OPEN);
		
		setupListeners();
		
		sendTerminationRequest(localStack.generateNewSessionID());
		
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
		
		stopRelay();
		
		assertEquals(derReceived.get(), 0L);
		assertEquals(strReceived.get(), 0L);
		assertEquals(counter(linkStaReceived, ResultCodes.DIAMETER_UNKNOWN_SESSION_ID).get(), 1L);
		assertEquals(totalLinkSta(), 1L);
		assertEquals(headers("STR"), Arrays.asList(eapApplicationId));
		assertEquals(headers("STA"), Arrays.asList(eapApplicationId));
		assertEquals(errorsReceived.get(), 0L);
		assertEquals(timeoutsReceived.get(), 0L);
	}
	
	/** STR with header 0, no local package for it: exactly one STA 3007. */
	@Test
	public void testZeroHeaderSessionTermination() throws Exception
	{
		zeroStrHeader = true;
		startRelay();
		super.setupRemote(serverPort, relayClientPort);
		super.setupLocal(relayPort, clientPort);
		
		try
		{
			Thread.sleep(reconnectTimeout * 2);
		}
		catch(InterruptedException ex)
		{
			
		}
		
		assertEquals(localStack.getNetworkManager().getLink(localLinkID).getPeerState(),PeerStateEnum.OPEN);
		assertEquals(serverStack.getNetworkManager().getLink(localLinkID).getPeerState(),PeerStateEnum.OPEN);
		
		setupListeners();
		
		sendTerminationRequest(localStack.generateNewSessionID());
		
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
		
		stopRelay();
		
		assertEquals(strReceived.get(), 0L);
		assertEquals(counter(linkStaReceived, ResultCodes.DIAMETER_APPLICATION_UNSUPPORTED).get(), 1L);
		assertEquals(totalLinkSta(), 1L);
		assertEquals(headers("STR"), Arrays.asList(0L));
		assertEquals(headers("STA"), Arrays.asList(0L));
	}
	
	private void setupListeners()
	{
		final EAPProviderImpl serverProvider = (EAPProviderImpl)serverStack.getProvider(eapApplicationId, Package.getPackage("com.mobius.software.telco.protocols.diameter.commands.eap"));
		serverProvider.setServerListener(generator.generateID(), new ServerListener()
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
			public void onInitialRequest(EAPRequest request, ServerAuthSession<EAPAnswer, ReAuthRequest, AbortSessionRequest, SessionTerminationAnswer> session, String linkID, AsyncCallback callback)
			{
				serverSession.set(session);
				Long resultCode = ResultCodes.DIAMETER_SUCCESS;
				if(derReceived.incrementAndGet()==1)
					resultCode = ResultCodes.DIAMETER_MULTI_ROUND_AUTH;
				
				try
				{
					EAPAnswer answer = serverProvider.getMessageFactory().createEAPAnswer(server1Host, remoteRealm, request.getHopByHopIdentifier(), request.getEndToEndIdentifier(), resultCode, request.getSessionId(), AuthRequestTypeEnum.AUTHORIZE_AUTHENTICATE);
					session.sendInitialAnswer(answer, errorCallback("DEA"));
				}
				catch(DiameterException ex)
				{
					errorsReceived.incrementAndGet();
					logger.error("EAP server: could not create DEA:" + ex.getMessage(), ex);
				}
			}
			
			@Override
			public void onReauthAnswer(ReAuthAnswer answer, ServerAuthSession<EAPAnswer, ReAuthRequest, AbortSessionRequest, SessionTerminationAnswer> session, String linkID, AsyncCallback callback)
			{
			}
			
			@Override
			public void onSessionTerminationRequest(SessionTerminationRequest request, ServerAuthSession<EAPAnswer, ReAuthRequest, AbortSessionRequest, SessionTerminationAnswer> session, String linkID, AsyncCallback callback)
			{
				strReceived.incrementAndGet();
				try
				{
					SessionTerminationAnswer answer = serverProvider.getMessageFactory().createSessionTerminationAnswer(server1Host, remoteRealm, request.getHopByHopIdentifier(), request.getEndToEndIdentifier(), ResultCodes.DIAMETER_SUCCESS, request.getSessionId());
					session.sendSessionTerminationAnswer(answer, errorCallback("STA"));
				}
				catch(DiameterException ex)
				{
					errorsReceived.incrementAndGet();
					logger.error("EAP server: could not create STA:" + ex.getMessage(), ex);
				}
			}
			
			@Override
			public void onAbortSessionAnswer(AbortSessionAnswer answer, ServerAuthSession<EAPAnswer, ReAuthRequest, AbortSessionRequest, SessionTerminationAnswer> session, String linkID, AsyncCallback callback)
			{
				if(answer.getResultCode()!=null && answer.getResultCode()==ResultCodes.DIAMETER_SUCCESS)
					successAsaReceived.incrementAndGet();
			}
		});
		
		final EAPProviderImpl provider = (EAPProviderImpl)localStack.getProvider(eapApplicationId, Package.getPackage("com.mobius.software.telco.protocols.diameter.commands.eap"));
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
			public void onInitialAnswer(EAPAnswer answer, ClientAuthSession<EAPRequest, ReAuthAnswer, AbortSessionAnswer, SessionTerminationRequest> session, String linkID, AsyncCallback callback)
			{
				if(answer.getResultCode()==null)
					return;
				
				if(answer.getResultCode()==ResultCodes.DIAMETER_SUCCESS)
				{
					successDeaReceived.incrementAndGet();
					clientSession.set(session);
				}
				else if(answer.getResultCode()==ResultCodes.DIAMETER_MULTI_ROUND_AUTH)
				{
					multiRoundDeaReceived.incrementAndGet();
					sendInitialRequest(session, session.getID());
				}
			}
			
			@Override
			public void onReauthRequest(ReAuthRequest request, ClientAuthSession<EAPRequest, ReAuthAnswer, AbortSessionAnswer, SessionTerminationRequest> session, String linkID, AsyncCallback callback)
			{
			}
			
			@Override
			public void onSessionTerminationAnswer(SessionTerminationAnswer answer, ClientAuthSession<EAPRequest, ReAuthAnswer, AbortSessionAnswer, SessionTerminationRequest> session, String linkID, AsyncCallback callback)
			{
				if(answer.getResultCode()!=null && answer.getResultCode()==ResultCodes.DIAMETER_SUCCESS)
					successStaReceived.incrementAndGet();
			}
			
			@Override
			public void onAbortSessionRequest(AbortSessionRequest request, ClientAuthSession<EAPRequest, ReAuthAnswer, AbortSessionAnswer, SessionTerminationRequest> session, String linkID, AsyncCallback callback)
			{
				asrReceived.incrementAndGet();
				try
				{
					AbortSessionAnswer answer = provider.getMessageFactory().createAbortSessionAnswer("local.mobius-software.com", remoteRealm, request.getHopByHopIdentifier(), request.getEndToEndIdentifier(), ResultCodes.DIAMETER_SUCCESS, request.getSessionId());
					session.sendAbortSessionAnswer(answer, errorCallback("ASA"));
				}
				catch(DiameterException ex)
				{
					errorsReceived.incrementAndGet();
					logger.error("EAP client: could not create ASA:" + ex.getMessage(), ex);
				}
			}
		});
		
		localStack.getNetworkManager().addNetworkListener(generator.generateID().toString(), new NetworkListener()
		{
			@Override
			public void onMessage(DiameterMessage message, String linkID, AsyncCallback callback)
			{
				if(message instanceof SessionTerminationAnswer)
					counter(linkStaReceived, ((SessionTerminationAnswer)message).getResultCode()).incrementAndGet();
			}
		});
	}
	
	private void openSession() throws Exception
	{
		EAPProviderImpl provider = (EAPProviderImpl)localStack.getProvider(eapApplicationId, Package.getPackage("com.mobius.software.telco.protocols.diameter.commands.eap"));
		EAPRequest request = new EAPRequestImpl("local.mobius-software.com", remoteRealm, null, remoteRealm, false, localStack.generateNewSessionID(), AuthRequestTypeEnum.AUTHORIZE_AUTHENTICATE, Unpooled.wrappedBuffer(new byte[] { 0x02, 0x01, 0x00, 0x04 }));
		EAPAuthClientSession session = provider.getSessionFactory().createClientSession(request);
		session.sendInitialRequest(request, errorCallback("DER"));
	}
	
	private void sendInitialRequest(ClientAuthSession<EAPRequest, ReAuthAnswer, AbortSessionAnswer, SessionTerminationRequest> session, String sessionID)
	{
		try
		{
			EAPRequest request = new EAPRequestImpl("local.mobius-software.com", remoteRealm, null, remoteRealm, false, sessionID, AuthRequestTypeEnum.AUTHORIZE_AUTHENTICATE, Unpooled.wrappedBuffer(new byte[] { 0x02, 0x02, 0x00, 0x04 }));
			session.sendInitialRequest(request, errorCallback("DER"));
		}
		catch(DiameterException ex)
		{
			errorsReceived.incrementAndGet();
			logger.error("EAP client: could not create DER:" + ex.getMessage(), ex);
		}
	}
	
	private void sendTerminationRequest(String sessionID) throws Exception
	{
		EAPProviderImpl provider = (EAPProviderImpl)localStack.getProvider(eapApplicationId, Package.getPackage("com.mobius.software.telco.protocols.diameter.commands.eap"));
		SessionTerminationRequest request = provider.getMessageFactory().createSessionTerminationRequest("local.mobius-software.com", remoteRealm, null, remoteRealm, sessionID, TerminationCauseEnum.DIAMETER_LOGOUT);
		localStack.sendRequest(request, errorCallback("STR"));
	}
	
	private AsyncCallback errorCallback(final String command)
	{
		return new AsyncCallback()
		{
			@Override
			public void onSuccess()
			{
			}
			
			@Override
			public void onError(DiameterException ex)
			{
				errorsReceived.incrementAndGet();
				logger.error("EAP: could not send " + command + ":" + ex.getMessage(), ex);
			}
		};
	}
	
	private void startRelay() throws IOException
	{
		relaySocket = new ServerSocket();
		relaySocket.setReuseAddress(true);
		relaySocket.bind(new InetSocketAddress(node1Address, relayPort));
		Thread acceptor = new Thread("EAP relay")
		{
			@Override
			public void run()
			{
				try
				{
					while(true)
					{
						Socket client = relaySocket.accept();
						Socket server = new Socket();
						server.setReuseAddress(true);
						client.setSoLinger(true, 0);
						server.setSoLinger(true, 0);
						try
						{
							server.bind(new InetSocketAddress(node1Address, relayClientPort));
							server.connect(new InetSocketAddress(node1Address, serverPort));
						}
						catch(IOException ex)
						{
							logger.warn("EAP relay: could not reach the server:" + ex.getMessage());
							client.close();
							server.close();
							continue;
						}
						
						startPipe(client, server, zeroStrHeader);
						startPipe(server, client, false);
					}
				}
				catch(IOException ex)
				{
					
				}
			}
		};
		acceptor.setDaemon(true);
		acceptor.start();
	}
	
	private void startPipe(final Socket from, final Socket to, final boolean zeroStr)
	{
		Thread pipe = new Thread("EAP relay pipe")
		{
			@Override
			public void run()
			{
				try
				{
					DataInputStream in = new DataInputStream(from.getInputStream());
					OutputStream out = to.getOutputStream();
					byte[] header = new byte[20];
					while(true)
					{
						in.readFully(header);
						int length = ((header[1] & 0xFF) << 16) | ((header[2] & 0xFF) << 8) | (header[3] & 0xFF);
						byte[] body = new byte[length - 20];
						in.readFully(body);
						// STR request: Application-ID set to 0
						if(zeroStr && (header[4] & 0x80) != 0 && commandCode(header) == CommandCodes.SESSION_TERMINATION)
							Arrays.fill(header, 8, 12, (byte)0);
						
						recordHeader(header);
						out.write(header);
						out.write(body);
						out.flush();
					}
				}
				catch(IOException ex)
				{
					
				}
				
				try
				{
					from.close();
					to.close();
				}
				catch(IOException ex)
				{
					
				}
			}
		};
		pipe.setDaemon(true);
		pipe.start();
	}
	
	private void recordHeader(byte[] header)
	{
		boolean isRequest = (header[4] & 0x80) != 0;
		long applicationId = (((header[8] & 0xFF) << 24) | ((header[9] & 0xFF) << 16) | ((header[10] & 0xFF) << 8) | (header[11] & 0xFF)) & 0xFFFFFFFFL;
		String name = null;
		switch(commandCode(header))
		{
			case CommandCodes.EAP:
				name = isRequest ? "DER" : "DEA";
				break;
			case CommandCodes.ABORT_SESSION:
				name = isRequest ? "ASR" : "ASA";
				break;
			case CommandCodes.SESSION_TERMINATION:
				name = isRequest ? "STR" : "STA";
				break;
			default:
				return;
		}
		
		headers(name).add(applicationId);
	}
	
	private static int commandCode(byte[] header)
	{
		return ((header[5] & 0xFF) << 16) | ((header[6] & 0xFF) << 8) | (header[7] & 0xFF);
	}
	
	private void stopRelay() throws IOException
	{
		if(relaySocket!=null)
		{
			relaySocket.close();
			relaySocket = null;
		}
	}
	
	private void assertSessionOpened()
	{
		assertEquals(derReceived.get(), 2L);
		assertEquals(multiRoundDeaReceived.get(), 1L);
		assertEquals(successDeaReceived.get(), 1L);
		assertEquals(headers("DER"), Arrays.asList(eapApplicationId, eapApplicationId));
		assertEquals(headers("DEA"), Arrays.asList(eapApplicationId, eapApplicationId));
	}
	
	private List<Long> headers(String name)
	{
		List<Long> result = headersSeen.get(name);
		if(result==null)
		{
			headersSeen.putIfAbsent(name, Collections.synchronizedList(new ArrayList<Long>()));
			result = headersSeen.get(name);
		}
		
		return result;
	}
	
	private long totalLinkSta()
	{
		long result = 0L;
		for(AtomicLong currCounter : linkStaReceived.values())
			result += currCounter.get();
		
		return result;
	}
	
	private static AtomicLong counter(ConcurrentHashMap<Long, AtomicLong> counters, Long key)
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
