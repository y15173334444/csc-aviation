package io.github.y15173334444.csc_aviation.node;

import net.minecraft.core.BlockPos;

/**
 * 节点输入卫生（纯函数）：寻址文本解析。畸形输入 fail-closed（返回 null），不抛异常。
 * <p>Node input hygiene (pure functions): addressing-text parsing. Malformed input fails
 * closed to null and never throws.</p>
 */
public final class NodeInputs {

    private NodeInputs() {}

    /** 解析 {@code "x y z"}（分隔符为空白或逗号）；任何畸形输入 → null。/ Parses
     *  {@code "x y z"} (whitespace or comma separators); malformed → null.
     *  @param text 文本 / the text
     *  @return 坐标；畸形为 null / the position; null when malformed */
    public static BlockPos parsePos(String text) {
        if (text == null || text.isBlank() || text.length() > 64) return null;
        String[] parts = text.trim().split("[,\\s]+", -1);
        if (parts.length != 3) return null;
        try {
            return new BlockPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1]),
                Integer.parseInt(parts[2]));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    /** 寻址决议：{@code pos} 留空 = 宿主自己（自持图用法）；填了就解析（远程直连）；
     *  畸形输入仍然 fail-closed → null（垃圾文本不是「留空」）。/ Addressing ruling:
     *  a blank {@code pos} targets the host itself (self-hosted graph); a filled one is
     *  parsed (remote-direct); malformed text still fails closed to null (garbage is not
     *  "left blank").
     *  @param posText 寻址文本 / the addressing text
     *  @param hostPos 宿主坐标 / the host position
     *  @return 目标坐标 / the target position */
    public static BlockPos resolveTarget(String posText, BlockPos hostPos) {
        if (posText == null || posText.isBlank()) return hostPos;
        return parsePos(posText);
    }
}
