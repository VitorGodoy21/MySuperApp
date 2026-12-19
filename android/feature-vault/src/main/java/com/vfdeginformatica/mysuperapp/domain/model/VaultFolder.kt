package com.vfdeginformatica.mysuperapp.domain.model

/**
 * Pasta do cofre. É só organização: vive no índice cifrado (e no manifesto cifrado do backup),
 * nunca como diretório real no aparelho nem no servidor.
 */
data class VaultFolder(
    val id: String,
    val name: String,
    /** `null` = raiz. */
    val parentId: String? = null,
    val createdAt: Long = 0,
    val updatedAt: Long = 0,
) {
    companion object {
        const val MAX_NAME_LENGTH = 60
        const val MAX_DEPTH = 8
        const val MAX_FOLDERS = 1_000

        fun cleanName(raw: String): String = VaultEntry.cleanName(raw).take(MAX_NAME_LENGTH).trim()
    }
}

/** Árvore de pastas consistente: sem ids repetidos, pais inexistentes nem ciclos. */
class VaultTree(folders: List<VaultFolder>) {
    val folders: List<VaultFolder> = normalizeVaultFolders(folders)
    private val byId = this.folders.associateBy { it.id }
    private val byParent = this.folders.groupBy { it.parentId }

    operator fun get(id: String?): VaultFolder? = id?.let(byId::get)

    fun children(parentId: String?): List<VaultFolder> =
        byParent[parentId].orEmpty().sortedBy { it.name.vaultSearchKey() }

    /** Da raiz até a pasta; vazio para a raiz ou para uma pasta desconhecida. */
    fun path(id: String?): List<VaultFolder> {
        val path = ArrayList<VaultFolder>()
        var current = this[id]
        while (current != null) {
            path += current
            current = this[current.parentId]
        }
        return path.asReversed()
    }

    fun pathLabel(id: String?): String = path(id).joinToString(" / ") { it.name }

    fun depth(id: String?): Int = path(id).size

    /** A pasta e todas as que estão dentro dela. */
    fun subtree(id: String): Set<String> {
        if (id !in byId) return emptySet()
        val found = LinkedHashSet<String>()
        val pending = ArrayDeque(listOf(id))
        while (pending.isNotEmpty()) {
            val next = pending.removeFirst()
            if (found.add(next)) byParent[next].orEmpty().forEach { pending += it.id }
        }
        return found
    }

    /** Níveis ocupados pela pasta e pelo que há dentro dela (1 = sem subpastas). */
    fun height(id: String): Int = 1 + (byParent[id].orEmpty().maxOfOrNull { height(it.id) } ?: 0)

    fun hasSibling(parentId: String?, name: String, excludeId: String? = null): Boolean {
        val key = name.vaultSearchKey()
        return byParent[parentId].orEmpty().any { it.id != excludeId && it.name.vaultSearchKey() == key }
    }

    /** [name], ou [name] com sufixo " (2)", " (3)"… quando já há uma irmã com esse nome. */
    fun uniqueName(parentId: String?, name: String, excludeId: String? = null): String {
        if (!hasSibling(parentId, name, excludeId)) return name
        var number = 2
        while (true) {
            val suffix = " ($number)"
            val candidate = name.take(VaultFolder.MAX_NAME_LENGTH - suffix.length).trim() + suffix
            if (!hasSibling(parentId, candidate, excludeId)) return candidate
            number++
        }
    }
}

/** Mantém a primeira pasta de cada id, leva à raiz as de pai inexistente e desfaz ciclos. */
fun normalizeVaultFolders(folders: List<VaultFolder>): List<VaultFolder> {
    val byId = LinkedHashMap<String, VaultFolder>()
    folders.forEach { if (it.id.isNotEmpty()) byId.putIfAbsent(it.id, it) }
    byId.values.toList().forEach { folder ->
        val parent = folder.parentId
        if (parent != null && (parent == folder.id || parent !in byId)) byId[folder.id] = folder.copy(parentId = null)
    }
    // Em ordem de id, a menor pasta de cada ciclo é a que vai para a raiz, em qualquer aparelho.
    byId.keys.sorted().forEach { id ->
        var current = byId.getValue(id).parentId
        var steps = 0
        while (current != null && steps <= byId.size) {
            if (current == id) {
                byId[id] = byId.getValue(id).copy(parentId = null)
                break
            }
            current = byId.getValue(current).parentId
            steps++
        }
    }
    return byId.values.toList()
}

/**
 * Traz para [local] as pastas de [cloud] que já existem aqui ou estão em [create], ficando com a
 * versão alterada por último. Nunca apaga pastas; nomes repetidos entre irmãs ganham sufixo.
 */
fun adoptVaultFolders(local: List<VaultFolder>, cloud: List<VaultFolder>, create: Set<String>): List<VaultFolder> {
    val result = LinkedHashMap<String, VaultFolder>()
    local.forEach { result.putIfAbsent(it.id, it) }
    val incoming = normalizeVaultFolders(cloud).filter { it.id in result || it.id in create }
    val known = result.keys + incoming.map { it.id }
    val changed = ArrayList<String>()
    incoming.forEach { remote ->
        val current = result[remote.id]
        if (current != null && remote.updatedAt <= current.updatedAt) return@forEach
        val parentKnown = remote.parentId == null || remote.parentId in known
        // Um pai que este aparelho não tem não é criado por tabela. A pasta daqui fica como está, com
        // a data dela, para a diferença continuar visível até o caminho inteiro ser trazido.
        if (!parentKnown && current != null) return@forEach
        result[remote.id] = remote.copy(
            name = VaultFolder.cleanName(remote.name).ifBlank { "Pasta" },
            parentId = remote.parentId.takeIf { parentKnown },
        )
        changed += remote.id
    }
    var folders = normalizeVaultFolders(result.values.toList())
    changed.forEach { id ->
        val folder = folders.first { it.id == id }
        val name = VaultTree(folders).uniqueName(folder.parentId, folder.name, id)
        if (name != folder.name) folders = folders.map { if (it.id == id) it.copy(name = name) else it }
    }
    return folders
}
