package com.rexmee.app.core.extensions

import com.rexmee.app.core.*
import org.json.JSONObject

/** Closed Media Organizer batch ABI. Bind only the named, verified operations. */
internal class BatchContract(raw: JSONObject) {
    private val rules = requireNotNull(raw.optJSONObject("batch")) { "请从官方目录更新 Media Organizer 至 1.15.0" }
    private val channels = rules.rows("classify")
    private val work = rules.getJSONObject("work")
    private val actions = work.getJSONObject("actions")
    private val queue = rules.getJSONObject("queue")
    init {
        require(queue.words("unit") == listOf("type","id") &&
            queue.getString("order") == "serialVerifiedWorks" && queue.getString("preflight") == "allSelected" &&
            queue.getString("folder") == "reuse" && queue.getString("coverage") == "exactListedMembers" &&
            queue.words("priority") == listOf("work","branch","leaf") &&
            queue.words("operations") == listOf("rename","transfer") && queue.getString("verify") == "parentFidAndTree")
        require(rules.get("schemaVersion") == 1 && rules.getString("selection") == "verifiedDescendants" &&
            rules.getString("deduplicate") == "fid" && rules.words("identity") == listOf("type","id") &&
            rules.getString("review") == "oneSnapshot" && rules.getString("conflicts") == "allMembersAndAssets" &&
            rules.getString("execution") == "verifiedSteps" && rules.getString("unknown") == "retain" &&
            rules.get("contentRead") == false && channels.map { it.getString("evidence") } ==
                listOf("indexOrSeriesRoot","remainingVideo") &&
            channels.map { it.getString("type") } == listOf("tv","movie") &&
            channels.map { it.getString("recipe") } == listOf("hierarchy","work") &&
            work.getString("scope") == "selectedMembers" && work.getString("ownership") == "workBusiness" &&
            work.getString("category") == "movieTarget" && work.getString("naming") == "planMovieName" &&
            work.getString("supplies") == ScrapePlanRules.ENTRY && work.words("layout") == listOf("work","leaf"))
        require(operation(WorkTransfer.Action.ORGANIZE) == OrganizePreviewRules.OPERATION &&
            operation(WorkTransfer.Action.SCRAPE) == ScrapePlanRules.ENTRY &&
            operation(WorkTransfer.Action.PUBLISH) == TransferMovieRecognitionRules.OPERATION &&
            operation(WorkTransfer.Action.RETURN) == TransferMovieRecognitionRules.OPERATION)
    }
    fun operation(action: WorkTransfer.Action) = actions.getString(action.name)
    fun channel(indexed: Boolean) = channels.first {
        it.getString("evidence") == "remainingVideo" || indexed
    }.getString("recipe")
}

/** Projection of the existing work and scrape recipes into a shared member queue.
 * Metadata comes from capability calls, never by opening existing drive content. */
internal class BatchWorkRecipe(
    private val policy: WorkBusinessPolicy, private val scrape: ScrapePlanRules,
    private val organize: OrganizePreviewRules, private val transfer: TransferMovieRecognitionRules,
    private val parse: (String) -> FilenameAnalysis?, private val search: (MovieIdentity) -> List<DiscoveryTitle>,
    private val detail: (Int) -> TmdbMovieMetadata, private val titles: (Int,String) -> List<MovieTitleChoice>,
    private val name: (String,String,Int,Int) -> ScrapeReadyMovieName,
    private val images: (Int) -> TmdbArtworkGallery,
    private val requests: MovieRequests = MovieRequests(search)
) {
    private val ownership = policy.ownership
    init {
        require(listOf(scrape.packageHash,organize.packageHash,transfer.packageHash).all { it == policy.packageHash })
    }
    fun discover(area: ScannedArea, file: ScannedCloudItem, action: WorkTransfer.Action,
                 operation: String, guard: (String) -> Unit, current: () -> Boolean): IndexReview {
        guard(file.path)
        require(file.size != null && file.size >= 0) { "文件大小未核实" }
        val parent = area.entries.singleOrNull { it.fid == file.parentFid && it.folder }
        val root = file.parentFid == area.rootFid || parent != null && parent.parentFid == area.rootFid &&
            parent.name.lowercase() in policy.work.protectedCategories
        require(root || parent != null)
        require(!ownership.recognition.excluded.containsMatchIn(file.name)) { "附属内容，保持原样" }
        val id = requests.identity(area,file,ownership,ownership.resolveId(area,file,parent?.name,root),parse)
        val subject = if (operation == ScrapePlanRules.ENTRY) scrape.identify(area,file) else null
        if (subject != null) require(id == subject.tmdbId) { "源文件与作品夹身份不一致" }
        if (operation == OrganizePreviewRules.OPERATION) require(organize.eligible(file)) { "正片不符合整理规则" }
        val preview = if (id != null) null else when (operation) {
            OrganizePreviewRules.OPERATION -> organize.preview(area,listOf(file),guard,parse,
                { _,_ -> error("身份已变化") },search,{ !current() },{},requests=requests)
            TransferMovieRecognitionRules.OPERATION -> transfer.preview(area,file,action,guard,guard,
                parse,search,{ !current() },{},requests=requests)
            else -> error("缺少可核实的作品身份")
        }
        val review = preview?.reviews?.singleOrNull()
        val recommendation = review?.let { it.candidatePolicy.uniqueExact(it.candidates,it.hints)?.id }
        val options = review?.candidates.orEmpty().map { candidate ->
            CatalogOption(candidate.id,candidate.title,candidate.year,candidate.originalTitle,
                candidate.posterPath,candidate.completePage,emptyList(),review?.hints?.let { review.candidatePolicy.score(candidate,it) },
                exact=review?.hints?.let { review.candidatePolicy.isExact(candidate,it) } == true)
        }
        require(id != null || review != null) { preview?.skipped?.firstOrNull() ?: "未找到可核实作品" }
        val src = IndexedSource(file,0,IntRange.EMPTY,review?.hints?.primaryTitle ?: file.name,
            review?.hints?.year,false,parent,emptyList(),"movie")
        // A unique recommendation shares one editable decision across versions.
        // It remains distinct from an independently verified ID.
        val group = if (recommendation != null) listOf(src.type,"recommendation",recommendation.toString())
            else listOf(src.type,"file",file.fid)
        return IndexReview(src,id,options,group,recommendation,review?.searchFailure)
    }

    fun candidates(source: IndexedSource, query: MovieIdentity): List<CatalogOption> {
        val ranking = organize.ranking
        val hints = AutoMovieSearchHints(source.year ?: 0, source.query, listOf(source.query),source.file.name)
        return ranking.ordered(search(query).filter(ranking::accepts),hints).map { movie ->
            CatalogOption(movie.id,movie.title,movie.year,movie.originalTitle,
                movie.posterPath,movie.completePage,emptyList(),ranking.score(movie,hints),ranking.isExact(movie,hints))
        }
    }

    private val details = mutableMapOf<Int,TmdbMovieMetadata>()
    private val translations = mutableMapOf<Int,List<MovieTitleChoice>>()
    private val galleries = mutableMapOf<Int,TmdbArtworkGallery?>()
    fun item(review: HierarchyReview, src: IndexedSource, id: Int, destination: String,
             supply: Boolean, carry: Boolean, guard: (String) -> Unit): HierarchyItem {
        val file = src.file
        val area = review.before
        val owner = src.container
        val subject = if (!policy.work.route(review.action).members) scrape.identify(area,file) else null
        val canonical = if (!supply && !policy.assetRules.mode(review.action).requireDetails &&
            review.workNaming[id] == null) ownership.canonicalIdentity(file,owner,id) else null
        val metadata = if (canonical == null) details.getOrPut(id) { detail(id) } else null
        require(metadata == null || metadata.id == id && metadata.year in 1900..2099) { "TMDB 身份或年份未核实" }
        val candidate = review.rows.single { it.source == src }.options.singleOrNull { it.id == id }
        val year = subject?.year ?: metadata?.year ?: requireNotNull(canonical).second
        if (candidate != null) require(candidate.year.toIntOrNull() == year) { "候选年份已变化" }
        val original = metadata?.let { it.originalTitle.ifBlank { it.title } } ?: requireNotNull(canonical).first
        val choices = if (metadata != null) translations.getOrPut(id) { titles(id,original) } else emptyList()
        val chosen = review.workNaming[id]?.also { require(it in choices) { "片名候选已变化" } }
        val title = subject?.title ?: MediaScrapeNaming.safeTitle(chosen?.title ?: canonical?.first ?:
            ownership.existingTitle(area,file,id,year) ?:
            choices.firstOrNull { it.key == review.language }?.title ?:
            if (review.language == "original") original else metadata?.title?.ifBlank { original } ?: original)
        val naming = name(file.name,title,year,id)
        val folder = subject?.folder?.name ?: naming.folder
        val filename = subject?.movie?.name ?: naming.filename
        val work = "$destination/${folder.component()}"
        require(subject == null || subject.folder.path == work && subject.tmdbId == id)
        guard(work)
        val gallery = if (supply) {
            if (!galleries.containsKey(id)) galleries[id] = runCatching { images(id) }.getOrNull()
            galleries[id]
        } else null
        val artwork = review.movieArtwork[id]
        require(artwork?.first == null || gallery?.posters?.any { it.originalUrl == artwork.first } == true)
        require(artwork?.second == null || gallery?.backdrops?.any { it.originalUrl == artwork.second } == true)
        val item = MediaAutoItem(file,title,year,id,null,original,scrape=metadata,approvedNaming=naming,
            gallery=gallery,selectedPosterUrl=artwork?.first,selectedBackdropUrl=artwork?.second)
        scrape.requireMetadata(review.action,item)
        val members = mutableListOf(HierarchyMember(file,"$work/${filename.component()}"))
        val shared = mutableListOf<HierarchyMember>()
        val siblings = area.entries.filter { it.parentFid == file.parentFid }
        if (carry) {
            val root = owner == null || owner.parentFid == area.rootFid &&
                owner.name.lowercase() in policy.work.protectedCategories
            // The same signed whole-folder evidence used by MovieWorkPlan. A
            // selected wrapper grants no ownership over a sibling's artwork.
            val folder = if (review.action == WorkTransfer.Action.PUBLISH && !root && owner != null &&
                area.entries.any { it.fid in review.selectedFolders && file.path.startsWith(it.path + "/") })
                transfer.folderCandidates(area,owner) { requests.analyze(it,parse) }.singleOrNull { file in it.versions } else null
            val selectedVideos = siblings.filter { !it.folder && ownership.video(it.name) }
            // Use the one reviewed identity for every actual video in a
            // complete source listing, regardless of the entry's cardinality.
            val dedicated = !root && owner != null &&
                (area.recursive || owner.path in area.listedPaths) &&
                selectedVideos.isNotEmpty() && selectedVideos.all { version ->
                    review.rows.singleOrNull { it.source.file == version && it.source.type == src.type }?.id == id
                }
            folder?.let { scope ->
                scope.verify(area)
                require(scope.identity == null || scope.identity == id) { "作品夹身份已变化" }
            }
            val bundle = ownership.classify(file,siblings,filename,id,owner?.name.orEmpty(),root,
                selectedDedicated=dedicated.takeIf { it })
            val related = policy.companions.candidates(area,file,id).filter { it.selectable && it.suggested }
            // Subtitle ownership is resolved once for movies and episodes together.
            for (source in siblings.filter { it != file && it.fid in bundle.names &&
                ownership.subtitleSuffix(file,it) == null }) {
                val target = if (dedicated || folder != null) bundle.names.getValue(source.fid) else {
                    val entry = related.singleOrNull { it.source == source } ?: continue
                    policy.companions.targetName(filename,entry)
                }
                val group = if (dedicated && selectedVideos.size > 1 &&
                    (ownership.artwork.matches(source.name) || source.name.equals(policy.ownershipRules.nfoName,true)))
                    shared else members
                group.add(HierarchyMember(source,"$work/${target.component()}",
                    reviewable=policy.reviewedCompanions(review.action)))
            }
        }
        (members + shared).forEach { guard(it.file.path); guard(it.target) }
        val slots = if (!supply) emptyList() else scrape.keys()
        val supplies = slots.mapNotNull { key ->
            val carried = (members.drop(1) + shared).filter { scrape.matches(key,it.target.substringAfterLast('/'),filename) }
            require(carried.size <= 1) { "资料归属冲突" }
            val explicit = when (key) {
                "poster" -> artwork?.first
                "fanart" -> artwork?.second
                else -> null
            }
            val replacement = carried.singleOrNull()?.takeIf { explicit != null &&
                policy.assetRules.mode(review.action).existingSelected == "REPLACE" }
            if (carried.isNotEmpty() && replacement == null) return@mapNotNull null
            val existing = subject?.inventory.orEmpty().filter { scrape.matches(key,it.name,filename) }
            require(existing.size <= 1 && existing.none { it.folder }) { "资料归属冲突" }
            val step = scrape.missingWorkStep(key,item,review.action)
            val target = replacement?.target ?: existing.singleOrNull()?.path ?: "$work/" + (step.name ?: scrape.placeholderName(key)).component()
            guard(target)
            val image = key != policy.ownershipRules.nfoName
            val kind = if (!image) null else if (key == "fanart") "background" else key
            val mime = when (step.action) {
                ScrapeAction.GENERATE -> "application/xml"
                ScrapeAction.DOWNLOAD -> "image/" + (policy.assetRules.imageExtension(requireNotNull(step.url))
                    ?.let { if (it == "jpg") "jpeg" else it } ?: error("图片格式未知"))
                else -> null
            }
            val xml = if (step.action == ScrapeAction.GENERATE)
                TmdbMovieScraper.movieNfo(requireNotNull(metadata),title,year,null,null) else null
            HierarchyAsset(listOf(target),xml,step.url,mime,"work",kind,replace=replacement?.file,chosen=when (kind) {
                "poster" -> artwork?.first != null
                "background" -> artwork?.second != null
                else -> false
            })
        }
        val label = IndexedName(folder,"","",filename,filename,naming,title,year)
        val option = CatalogOption(id,title,year.toString(),original,
            metadata?.posterUrl?.substringAfterLast('/')?.let { "/$it" },true,
            if (subject == null) choices else emptyList(),candidate?.score,exact=candidate?.exact == true)
        // Carried artwork/NFO can have no supply step. Keep its slot in the
        // display inventory only, including operations with supply disabled.
        val carriedMaterials = (members.drop(1) + shared).mapNotNull { member ->
            val kind = scrape.materialKind(member.target.substringAfterLast('/'),filename) ?: return@mapNotNull null
            HierarchyAsset(listOf(member.target),level="work",kind=kind.takeUnless { it == "nfo" })
        }
        return HierarchyItem(src,label,work,members,supplies,workPath=work,
            sharedMembers=shared,option=option,inventory=supplies + carriedMaterials,gallery=gallery,originalLanguage=metadata?.originalLanguage.orEmpty())
    }
}
