package aQute.bnd.lsp;

import java.io.InputStream;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.Future;

import org.eclipse.lsp4j.jsonrpc.Launcher;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Main {
	private static final Logger		logger						= LoggerFactory.getLogger(Main.class);
	static final String[]			XML_ENTITY_LIMIT_PROPERTIES	= {
		"jdk.xml.maxGeneralEntitySizeLimit",
		"jdk.xml.totalEntitySizeLimit",
		"jdk.xml.entityExpansionLimit",
	};

	public static void main(String[] args) {
		configureXmlEntityLimits();
		int port = -1;

		for (int i = 0; i < args.length; i++) {
			if ("--socket".equalsIgnoreCase(args[i]) && i + 1 < args.length) {
				try {
					port = Integer.parseInt(args[++i]);
				} catch (NumberFormatException e) {
					System.err.println("Invalid port number: " + args[i]);
					System.exit(1);
				}
			}
		}

		BndLanguageServer server = new BndLanguageServer();

		try {
			if (port > 0) {
				logger.info("Starting bnd Language Server on socket port {}", port);
				try (ServerSocket serverSocket = new ServerSocket(port)) {
					Socket socket = serverSocket.accept();
					startServer(server, socket.getInputStream(), socket.getOutputStream());
				}
			} else {
				logger.info("Starting bnd Language Server on stdio");
				startServer(server, System.in, System.out);
			}
		} catch (Exception e) {
			logger.error("bnd Language Server terminated with error", e);
			System.exit(1);
		}
	}

	/**
	 * Disable JDK 24+ JAXP entity size limits unless explicitly configured on
	 * the JVM command line, so large OSGi/P2 repository indexes can be parsed.
	 */
	static void configureXmlEntityLimits() {
		for (String property : XML_ENTITY_LIMIT_PROPERTIES) {
			if (System.getProperty(property) == null) {
				System.setProperty(property, "0");
			}
		}
	}

	private static void startServer(BndLanguageServer server, InputStream in, OutputStream out) throws Exception {
		Launcher<BndLanguageClient> launcher = Launcher.createLauncher(server, BndLanguageClient.class, in, out);
		server.connect(launcher.getRemoteProxy());
		Future<Void> listening = launcher.startListening();
		listening.get();
	}
}
