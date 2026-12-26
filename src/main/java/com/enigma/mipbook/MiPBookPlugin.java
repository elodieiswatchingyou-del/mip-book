package com.enigma.mipbook;

import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandExecutor;
import org.bukkit.command.CommandSender;
import org.bukkit.command.TabCompleter;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.BookMeta;
import org.bukkit.plugin.java.JavaPlugin;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.stream.Stream;

public final class MiPBookPlugin extends JavaPlugin implements CommandExecutor, TabCompleter {
    private static final int PAGE_LIMIT = 256;
    private static final int MAX_PAGES_PER_BOOK = 100;
    private static final int MAX_FILE_BYTES = 2 * 1024 * 1024;
    private Path articlesDirectory;

    @Override
    public void onEnable() {
        articlesDirectory = getDataFolder().toPath().resolve("articles");
        try {
            Files.createDirectories(articlesDirectory);
            createExampleArticle();
        } catch (IOException exception) {
            getLogger().severe("Could not prepare articles directory: " + exception.getMessage());
        }

        Objects.requireNonNull(getCommand("bookimport")).setExecutor(this);
        Objects.requireNonNull(getCommand("bookimport")).setTabCompleter(this);
        getLogger().info("MiP-Book enabled. Put UTF-8 .txt files in plugins/MiP-Book/articles/");
    }

    private void createExampleArticle() throws IOException {
        Path example = articlesDirectory.resolve("example.txt");
        if (Files.notExists(example)) {
            Files.writeString(example,
                    "MiP-Book 示例文章\\n\\n把自己的 .txt 文件放进 articles 文件夹，然后使用 /bookimport 文件名。\\n支持中文、英文和自然段。",
                    StandardCharsets.UTF_8);
        }
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 0) {
            sender.sendMessage(Component.text("用法：/bookimport <文件名|list|reload> [书名]"));
            return true;
        }

        if (args[0].equalsIgnoreCase("list")) {
            listArticles(sender);
            return true;
        }
        if (args[0].equalsIgnoreCase("reload")) {
            if (!sender.hasPermission("mipbook.admin")) {
                sender.sendMessage(Component.text("你没有权限执行此操作。"));
                return true;
            }
            try {
                Files.createDirectories(articlesDirectory);
                sender.sendMessage(Component.text("文章目录已重新扫描。"));
            } catch (IOException exception) {
                sender.sendMessage(Component.text("无法读取文章目录：" + exception.getMessage()));
            }
            return true;
        }
        if (!(sender instanceof Player player)) {
            sender.sendMessage(Component.text("请在游戏中由玩家执行此命令。"));
            return true;
        }
        if (!player.hasPermission("mipbook.admin")) {
            player.sendMessage(Component.text("你没有权限执行此操作。"));
            return true;
        }

        String fileName = args[0].toLowerCase(Locale.ROOT);
        if (!fileName.endsWith(".txt")) fileName += ".txt";
        if (!fileName.matches("[a-z0-9_\\-一-龥]+\\.txt")) {
            player.sendMessage(Component.text("文件名只能包含中文、英文、数字、下划线和短横线。"));
            return true;
        }

        Path file = articlesDirectory.resolve(fileName).normalize();
        if (!file.getParent().equals(articlesDirectory.normalize()) || Files.notExists(file)) {
            player.sendMessage(Component.text("找不到文章：" + fileName + "（请放入 articles 文件夹）"));
            return true;
        }
        try {
            long size = Files.size(file);
            if (size > MAX_FILE_BYTES) {
                player.sendMessage(Component.text("文章超过 2 MB，暂不导入。"));
                return true;
            }
            String article = Files.readString(file, StandardCharsets.UTF_8);
            if (article.isBlank()) {
                player.sendMessage(Component.text("这篇文章是空的。"));
                return true;
            }
            String title = args.length > 1 ? String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length)) : stripExtension(fileName);
            giveBooks(player, title, article);
        } catch (IOException exception) {
            player.sendMessage(Component.text("读取文章失败：" + exception.getMessage()));
            getLogger().warning("Failed to import " + fileName + ": " + exception.getMessage());
        }
        return true;
    }

    private void listArticles(CommandSender sender) {
        try (Stream<Path> files = Files.list(articlesDirectory)) {
            List<String> names = files.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".txt"))
                    .map(path -> path.getFileName().toString()).sorted().toList();
            sender.sendMessage(Component.text("可导入的文章（" + names.size() + "）：" + (names.isEmpty() ? "无" : String.join("、", names))));
        } catch (IOException exception) {
            sender.sendMessage(Component.text("无法读取文章目录。"));
        }
    }

    private void giveBooks(Player player, String title, String article) {
        List<String> pages = splitIntoPages(article);
        int totalBooks = (pages.size() + MAX_PAGES_PER_BOOK - 1) / MAX_PAGES_PER_BOOK;
        int given = 0;
        for (int bookIndex = 0; bookIndex < totalBooks; bookIndex++) {
            int from = bookIndex * MAX_PAGES_PER_BOOK;
            int to = Math.min(from + MAX_PAGES_PER_BOOK, pages.size());
            ItemStack item = new ItemStack(Material.WRITTEN_BOOK);
            BookMeta meta = (BookMeta) item.getItemMeta();
            String volumeTitle = totalBooks == 1 ? title : title + "（" + (bookIndex + 1) + "/" + totalBooks + "）";
            meta.title(Component.text(limitTitle(volumeTitle)));
            meta.author(Component.text("MiP Archive"));
            List<Component> bookPages = new ArrayList<>();
            for (String page : pages.subList(from, to)) bookPages.add(Component.text(page));
            meta.pages(bookPages);
            item.setItemMeta(meta);
            var leftovers = player.getInventory().addItem(item);
            leftovers.values().forEach(stack -> player.getWorld().dropItemNaturally(player.getLocation(), stack));
            given++;
        }
        player.sendMessage(Component.text("导入完成！共 " + pages.size() + " 页，已生成 " + given + " 本书。"));
    }

    private List<String> splitIntoPages(String text) {
        String normalized = text.replace("\\r\\n", "\\n").replace('\\r', '\\n');
        List<String> pages = new ArrayList<>();
        StringBuilder page = new StringBuilder();
        String[] paragraphs = normalized.split("\\n", -1);
        for (int i = 0; i < paragraphs.length; i++) {
            String paragraph = paragraphs[i];
            String remaining = paragraph;
            while (!remaining.isEmpty()) {
                int room = PAGE_LIMIT - page.length();
                if (room == 0) {
                    pages.add(page.toString());
                    page.setLength(0);
                    room = PAGE_LIMIT;
                }
                if (remaining.length() <= room) {
                    page.append(remaining);
                    remaining = "";
                } else {
                    int cut = safeCut(remaining, room);
                    int preferred = findPreferredBreak(remaining, cut);
                    if (preferred > 0) cut = preferred;
                    page.append(remaining, 0, cut);
                    remaining = remaining.substring(cut);
                    pages.add(page.toString());
                    page.setLength(0);
                }
            }
            if (i < paragraphs.length - 1) {
                if (page.length() < PAGE_LIMIT) page.append('\\n');
                else {
                    pages.add(page.toString());
                    page.setLength(0);
                }
            }
        }
        if (page.length() > 0 || pages.isEmpty()) pages.add(page.toString());
        return pages;
    }

    private int safeCut(String value, int limit) {
        int cut = Math.min(limit, value.length());
        if (cut > 0 && cut < value.length() && Character.isHighSurrogate(value.charAt(cut - 1))
                && Character.isLowSurrogate(value.charAt(cut))) cut--;
        return cut;
    }

    private int findPreferredBreak(String value, int max) {
        int floor = Math.max(1, max - 48);
        for (int i = max; i >= floor; i--) {
            char c = value.charAt(i - 1);
            if (Character.isWhitespace(c) || "，。！？；：、,.!?;:）】》」』”’".indexOf(c) >= 0) return i;
        }
        return max;
    }

    private String stripExtension(String name) {
        return name.substring(0, name.length() - 4);
    }

    private String limitTitle(String title) {
        return title.length() <= 32 ? title : title.substring(0, 32);
    }

    @Override
    public List<String> onTabComplete(CommandSender sender, Command command, String alias, String[] args) {
        if (args.length == 1) {
            List<String> suggestions = new ArrayList<>(List.of("list", "reload"));
            try (Stream<Path> files = Files.list(articlesDirectory)) {
                files.filter(Files::isRegularFile)
                        .filter(path -> path.getFileName().toString().endsWith(".txt"))
                        .map(path -> stripExtension(path.getFileName().toString()))
                        .forEach(suggestions::add);
            } catch (IOException ignored) { }
            String prefix = args[0].toLowerCase(Locale.ROOT);
            return suggestions.stream().filter(value -> value.toLowerCase(Locale.ROOT).startsWith(prefix)).toList();
        }
        return List.of();
    }
}
