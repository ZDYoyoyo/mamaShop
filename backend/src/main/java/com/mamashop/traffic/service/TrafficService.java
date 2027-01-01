package com.mamashop.traffic.service;

import com.mamashop.traffic.dto.SourceCount;
import com.mamashop.traffic.dto.TrafficResponse;
import com.mamashop.traffic.entity.VisitSource;
import com.mamashop.traffic.repository.VisitSourceRepository;
import java.net.URI;
import java.time.Clock;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 來源統計：客人從哪裡點進網站（後台「來源統計」頁）。
 *
 * <h2>為什麼自己記，不只看 Cloudflare Web Analytics</h2>
 * Cloudflare 的報表只顯示路徑、不顯示網址上的 ?from= 標記；IG、Threads 的 App 常常不傳來源，
 * 在 Cloudflare 上會被算成「直接」。這裡把連結標記也算進來，家人在後台就看得到，不用 SSH 查 Nginx 紀錄。
 *
 * <h2>怎麼判斷來源</h2>
 * <ol>
 *   <li>網址有連結標記（?from=threads）→ 用標記。ig、fb 這類簡寫換成和來源網站一樣的名稱，才會算在一起</li>
 *   <li>沒有標記 → 看從哪個網站點過來（referrer），認得的網站（臉書、IG、Threads、Google、LINE、YouTube）用名稱，
 *       其他網站一律 other（不存網址）</li>
 *   <li>都沒有 → direct（直接輸入網址、書籤，或 App 沒有傳來源）</li>
 * </ol>
 *
 * <h2>個資與濫用</h2>
 * 只存「台灣日期＋來源名稱＋次數」，不存 IP 與網址。這個 API 不用登入，任何人都能呼叫，所以：
 * 標記只接受英數字、- 和 _（最多 30 字）；一天最多 {@link #MAX_SOURCES_PER_DAY} 種來源，超過的算 other，
 * 有人亂送標記也不會讓資料表無限長大。次數本身可以被灌水，這是行銷參考用的數字，不拿來做任何決定或計費。
 */
@Service
public class TrafficService {

    static final ZoneId TAIPEI = ZoneId.of("Asia/Taipei");
    public static final String DIRECT = "direct";
    public static final String OTHER = "other";
    /** 一天最多記幾種來源（超過的算 other） */
    static final int MAX_SOURCES_PER_DAY = 30;
    /** 後台最多查多少天 */
    public static final int MAX_DAYS = 366;

    private static final Pattern TAG = Pattern.compile("^[a-z0-9_-]{1,30}$");
    /** 連結標記的簡寫 → 和來源網站一樣的名稱 */
    private static final Map<String, String> ALIASES = Map.of(
            "ig", "instagram",
            "fb", "facebook",
            "yt", "youtube");
    /** 網域結尾 → 來源名稱（例如 m.facebook.com、l.instagram.com 都對得到） */
    private static final Map<String, String> SITES = new LinkedHashMap<>();

    static {
        SITES.put("facebook.com", "facebook");
        SITES.put("fb.com", "facebook");
        SITES.put("fb.me", "facebook");
        SITES.put("instagram.com", "instagram");
        SITES.put("threads.net", "threads");
        SITES.put("threads.com", "threads");
        SITES.put("line.me", "line");
        SITES.put("youtube.com", "youtube");
        SITES.put("youtu.be", "youtube");
    }

    private static final Set<String> KNOWN = Set.of("facebook", "instagram", "threads", "google", "line", "youtube",
            DIRECT, OTHER);

    private final VisitSourceRepository repository;
    private final Clock clock;

    @Autowired
    public TrafficService(VisitSourceRepository repository) {
        this(repository, Clock.system(TAIPEI));
    }

    TrafficService(VisitSourceRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    /** 記錄一次造訪（前台每次打開網站記一次，同一個分頁重新整理不重複記，見前端 visits.js） */
    @Transactional
    public void record(String from, String referrer, String ownHost) {
        LocalDate today = LocalDate.now(clock.withZone(TAIPEI));
        String source = classify(from, referrer, ownHost);
        // 新的來源種類太多時算 other（不先查就 upsert 的話，亂送的標記會一直新增）。
        // 兩個請求同時檢查可能會多一兩種，沒關係，目的只是不要無限長大
        if (!KNOWN.contains(source) && !repository.existsByVisitDateAndSource(today, source)
                && repository.countByVisitDate(today) >= MAX_SOURCES_PER_DAY) {
            source = OTHER;
        }
        repository.increment(today, source);
    }

    static String classify(String from, String referrer, String ownHost) {
        if (from != null) {
            String tag = from.trim().toLowerCase(Locale.ROOT);
            if (TAG.matcher(tag).matches()) {
                return ALIASES.getOrDefault(tag, tag);
            }
        }
        String host = host(referrer);
        if (host == null || host.equals(ownHost) || host.endsWith("." + ownHost)) {
            return DIRECT;
        }
        for (Map.Entry<String, String> site : SITES.entrySet()) {
            if (host.equals(site.getKey()) || host.endsWith("." + site.getKey())) {
                return site.getValue();
            }
        }
        // google.com、google.com.tw、www.google.co.jp…
        if (host.matches("^(www\\.)?google(\\.[a-z]{2,3}){1,2}$")) {
            return "google";
        }
        return OTHER;
    }

    private static String host(String url) {
        if (url == null || url.isBlank()) {
            return null;
        }
        try {
            String host = URI.create(url.trim()).getHost();
            return host == null ? null : host.toLowerCase(Locale.ROOT);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** 最近 days 天（含今天）的統計 */
    @Transactional(readOnly = true)
    public TrafficResponse summary(int days) {
        LocalDate to = LocalDate.now(clock.withZone(TAIPEI));
        LocalDate from = to.minusDays(days - 1L);
        List<SourceCount> sources = repository.sumBySource(from, to);
        Map<LocalDate, List<VisitSource>> byDate = repository.findByVisitDateBetweenOrderByVisitDateDesc(from, to)
                .stream().collect(Collectors.groupingBy(VisitSource::getVisitDate));
        List<TrafficResponse.Day> daily = new ArrayList<>();
        for (LocalDate date = to; !date.isBefore(from); date = date.minusDays(1)) {
            List<SourceCount> counts = byDate.getOrDefault(date, List.of()).stream()
                    .map(v -> new SourceCount(v.getSource(), v.getVisits()))
                    .sorted(Comparator.comparingLong(SourceCount::visits).reversed().thenComparing(SourceCount::source))
                    .toList();
            daily.add(new TrafficResponse.Day(date, counts.stream().mapToLong(SourceCount::visits).sum(), counts));
        }
        long total = sources.stream().mapToLong(SourceCount::visits).sum();
        return new TrafficResponse(from, to, total, sources, daily);
    }
}
