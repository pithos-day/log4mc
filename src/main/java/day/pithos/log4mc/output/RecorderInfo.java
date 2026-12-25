package day.pithos.log4mc.output;

/**
 * 記録の出どころ。
 *
 * @param instance プラグインが有効になるたびに作る、一意な ID
 * @param serverId 分からなければ null
 * @param runId    分からなければ null
 */
public record RecorderInfo(String pluginVersion, String instance, String serverId, String runId) {}
