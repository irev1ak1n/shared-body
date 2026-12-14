package dev.sharedbody.body;

import dev.sharedbody.SharedBodyMod;
import dev.sharedbody.core.Assignment;
import dev.sharedbody.core.skin.SkinCache;
import dev.sharedbody.core.skin.SkinComposer;
import dev.sharedbody.core.skin.SkinSource;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import javax.imageio.ImageIO;

/**
 * Downloads participants' skins off the server thread, composes the body skin and returns it
 * as PNG bytes. Only Mojang texture hosts are contacted, never a URL a client could choose.
 */
public final class SkinService {
	private static final int MAX_DOWNLOAD_BYTES = 200_000;
	private static final ExecutorService POOL = Executors.newFixedThreadPool(2, r -> {
		Thread t = new Thread(r, "sharedbody-skins");
		t.setDaemon(true);
		return t;
	});
	private static final HttpClient HTTP = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
	private static final Map<String, CompletableFuture<int[]>> DOWNLOADS = new ConcurrentHashMap<>();
	private static final SkinCache COMPOSED = new SkinCache(32);
	private static final Map<Long, byte[]> PNGS = new ConcurrentHashMap<>();

	private SkinService() {
	}

	public record Input(UUID id, String url, boolean slim) {
	}

	static boolean allowedUrl(String url) {
		try {
			URI u = URI.create(url);
			String host = u.getHost();
			return "https".equals(u.getScheme()) && host != null && (host.equals("textures.minecraft.net") || host.endsWith(".minecraft.net"));
		} catch (RuntimeException e) {
			return false;
		}
	}

	private static CompletableFuture<int[]> download(String url) {
		if (url.isEmpty() || !allowedUrl(url)) {
			return CompletableFuture.completedFuture(null);
		}
		return DOWNLOADS.computeIfAbsent(url, u -> CompletableFuture.supplyAsync(() -> {
			try {
				HttpResponse<byte[]> r = HTTP.send(HttpRequest.newBuilder(URI.create(u)).timeout(Duration.ofSeconds(8)).build(),
					HttpResponse.BodyHandlers.ofByteArray());
				if (r.statusCode() != 200 || r.body().length > MAX_DOWNLOAD_BYTES) {
					return null;
				}
				BufferedImage img = ImageIO.read(new ByteArrayInputStream(r.body()));
				if (img == null || img.getWidth() != 64 || (img.getHeight() != 64 && img.getHeight() != 32)) {
					return null;
				}
				int[] px = new int[64 * img.getHeight()];
				img.getRGB(0, 0, 64, img.getHeight(), px, 0, 64);
				return px;
			} catch (Exception e) {
				SharedBodyMod.LOGGER.debug("Skin download failed for {}: {}", u, e.toString());
				return null;
			}
		}, POOL));
	}

	/** Composes the body skin for this assignment. The future completes off the server thread. */
	public static CompletableFuture<byte[]> compose(Assignment assignment, List<Input> inputs) {
		List<CompletableFuture<int[]>> downloads = new ArrayList<>();
		for (Input in : inputs) {
			downloads.add(download(in.url()));
		}
		return CompletableFuture.allOf(downloads.toArray(new CompletableFuture[0])).handle((v, err) -> {
			Map<UUID, SkinSource> sources = new HashMap<>();
			for (int i = 0; i < inputs.size(); i++) {
				int[] px = downloads.get(i).getNow(null);
				if (px != null) {
					sources.put(inputs.get(i).id(), new SkinSource(px, 64, px.length / 64, inputs.get(i).slim()));
				}
			}
			long key = SkinComposer.cacheKey(assignment, sources);
			byte[] cached = PNGS.get(key);
			if (cached != null) {
				return cached;
			}
			int[] atlas = COMPOSED.get(key);
			if (atlas == null) {
				atlas = SkinComposer.compose(assignment, sources);
				COMPOSED.put(key, atlas);
			}
			byte[] png = encode(atlas);
			if (PNGS.size() > 64) {
				PNGS.clear();
			}
			PNGS.put(key, png);
			return png;
		});
	}

	private static byte[] encode(int[] atlas) {
		BufferedImage img = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
		img.setRGB(0, 0, 64, 64, atlas, 0, 64);
		try (ByteArrayOutputStream out = new ByteArrayOutputStream()) {
			ImageIO.write(img, "png", out);
			return out.toByteArray();
		} catch (Exception e) {
			throw new IllegalStateException(e);
		}
	}
}
