package com.example.assignment.receiver;

import com.example.assignment.domain.Order;
import com.example.assignment.exception.OrderFtpTransferException;
import com.example.assignment.mapper.OrderFileFormatter;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.List;
import org.apache.commons.net.ftp.FTP;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPReply;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class CommonsNetFtpReceiver implements FtpReceiver {

	private final OrderFileFormatter orderFileFormatter;
	private final String host;
	private final int port;
	private final String username;
	private final String password;
	private final String remotePath;

	public CommonsNetFtpReceiver(
			OrderFileFormatter orderFileFormatter,
			@Value("${app.ftp.host}") String host,
			@Value("${app.ftp.port}") int port,
			@Value("${app.ftp.username}") String username,
			@Value("${app.ftp.password}") String password,
			@Value("${app.ftp.remote-path}") String remotePath) {
		this.orderFileFormatter = orderFileFormatter;
		this.host = host;
		this.port = port;
		this.username = username;
		this.password = password;
		this.remotePath = remotePath;
	}

	@Override
	public void send(List<Order> orders, int connectTimeoutMs, int dataTimeoutMs) {
		FTPClient ftpClient = new FTPClient();
		ftpClient.setControlEncoding("UTF-8");
		List<String> orderIds = Order.idsOf(orders);
		try {
			connect(ftpClient, connectTimeoutMs, orderIds);
			login(ftpClient, dataTimeoutMs, orderIds);
			upload(ftpClient, orders, orderIds);
		} catch (IOException e) {
			throw new OrderFtpTransferException("FTP 통신 중 오류가 발생했습니다.", orderIds, e);
		} finally {
			disconnectQuietly(ftpClient);
		}
	}

	private void connect(FTPClient ftpClient, int connectTimeoutMs, List<String> orderIds) throws IOException {
		ftpClient.setConnectTimeout(connectTimeoutMs);
		ftpClient.connect(host, port);
		if (!FTPReply.isPositiveCompletion(ftpClient.getReplyCode())) {
			throw new OrderFtpTransferException("FTP 서버 연결에 실패했습니다.", orderIds, null);
		}
	}

	private void login(FTPClient ftpClient, int dataTimeoutMs, List<String> orderIds) throws IOException {
		ftpClient.setSoTimeout(dataTimeoutMs);
		boolean loggedIn = ftpClient.login(username, password);
		if (!loggedIn) {
			throw new OrderFtpTransferException("FTP 로그인에 실패했습니다.", orderIds, null);
		}
		ftpClient.enterLocalPassiveMode();
		ftpClient.setFileType(FTP.BINARY_FILE_TYPE);
		ftpClient.changeWorkingDirectory(remotePath);
	}

	private void upload(FTPClient ftpClient, List<Order> orders, List<String> orderIds) throws IOException {
		String fileName = orderFileFormatter.generateFileName();
		byte[] content = orderFileFormatter.buildContent(orders);
		boolean stored = ftpClient.storeFile(fileName, new ByteArrayInputStream(content));
		if (!stored) {
			throw new OrderFtpTransferException("FTP 파일 업로드에 실패했습니다.", orderIds, null);
		}
	}

	private void disconnectQuietly(FTPClient ftpClient) {
		try {
			if (ftpClient.isConnected()) {
				ftpClient.disconnect();
			}
		} catch (IOException ignored) {
			// 연결 종료 실패는 이미 끝난 작업에 영향 없음
		}
	}
}
