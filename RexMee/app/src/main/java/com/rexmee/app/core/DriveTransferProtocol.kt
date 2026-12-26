package com.rexmee.app.core

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URL
import java.net.URLEncoder

/** Declarative, catalog-authenticated share and async task metadata protocol.
 * Only the four reviewed operations are admitted; no arbitrary request bodies,
 * credentials, methods, redirects or cloud file content acquisition. */
data class DriveTransferProtocol private constructor(
    val endpoints: Map<String,String>,
    val queries: Map<String,Map<String,String>>,
    val tokenFields: Map<String,String>, val saveFields: Map<String,String>,
    val visitLimit: Boolean, val saveAll: Boolean, val scene: String,
    val fields: Map<String,String>, val passwordCodes: Set<String>, val expiredCodes: Set<String>,
    val taskStates: Map<String,QuarkTransferState>, val pageSize: Int, val maxPage: Int, val maxBatch: Int
) {
    companion object {
        private val paths = mapOf("token" to "/1/clouddrive/share/sharepage/token",
            "detail" to "/1/clouddrive/share/sharepage/detail", "save" to "/1/clouddrive/share/sharepage/save",
            "task" to "/1/clouddrive/task")
        private val allowedQuery = mapOf("token" to setOf("pr","fr"), "save" to setOf("pr","fr"),
            "detail" to setOf("pr","fr","pwd_id","stoken","pdir_fid","_page","_size","_fetch_total","force","ver"),
            "task" to setOf("pr","fr","task_id","retry_index"))
        private val placeholders = mapOf("token" to emptySet(), "save" to emptySet(),
            "detail" to setOf("{share}","{token}","{parent}","{page}","{size}"), "task" to setOf("{task}"))
        private val role = Regex("[A-Za-z_][A-Za-z0-9_]{0,63}")
        private val scalar = Regex("[A-Za-z0-9_:.-]{1,64}")
        private fun strings(j: JSONObject): Map<String,String> =
            j.keys().asSequence().associateWith { k ->
                require(role.matches(k) && j.get(k) is String)
                j.getString(k)
            }
        private fun mapping(j: JSONObject, expected: Map<String,String>): Map<String,String> {
            val m = strings(j)
            // Independent safety allowlist of request fields; response field names
            // can change without changing host interpretation.
            require(m.keys == expected.keys && m.values.toSet() == expected.values.toSet() &&
                m.values.distinct().size == m.size)
            return m
        }
        private fun codes(j: JSONObject, key: String): Set<String> {
            val a=j.getJSONArray(key)
            require(a.length() in 1..8)
            return (0 until a.length()).map {
                require(a.get(it) is String)
                a.getString(it).also { v -> require(scalar.matches(v)) }
            }.toSet().also { require(it.size == a.length()) }
        }
        fun parse(j: JSONObject): DriveTransferProtocol {
            require(j.keys().asSequence().toSet() == setOf("version","endpoints","queries",
                "tokenFields","saveFields","fields","passwordCodes","expiredCodes","taskStates",
                "pageSize","maxPage","maxBatch","visitLimit","saveAll","scene") && j.getInt("version")==1) { "转存协议不兼容" }
            val endpoints=strings(j.getJSONObject("endpoints"))
            require(endpoints.keys==paths.keys)
            endpoints.forEach { (k,v) ->
                val uri=URI(v)
                require(uri.scheme=="https" && uri.host=="drive-pc.quark.cn" && uri.port==-1 &&
                    uri.userInfo==null && uri.rawPath==paths.getValue(k) &&
                    uri.rawQuery==null && uri.rawFragment==null)
            }
            val q=j.getJSONObject("queries")
            require(q.keys().asSequence().toSet()==paths.keys)
            val queries=paths.keys.associateWith { op ->
                val m=strings(q.getJSONObject(op)); val vars=placeholders.getValue(op)
                require(m.keys==allowedQuery.getValue(op) &&
                    m.values.filter { it in vars }.toSet()==vars &&
                    m.values.count { it in vars }==vars.size &&
                    m.values.all { it in vars || scalar.matches(it) })
                m
            }
            val token=mapping(j.getJSONObject("tokenFields"),mapOf("share" to "pwd_id",
                "passcode" to "passcode","visitLimit" to "support_visit_limit_private_share"))
            val save=mapping(j.getJSONObject("saveFields"),mapOf("ids" to "fid_list","tokens" to "fid_token_list",
                "share" to "pwd_id","token" to "stoken","parent" to "pdir_fid",
                "target" to "to_pdir_fid","all" to "pdir_save_all","exclude" to "exclude_fids","scene" to "scene"))
            // Preserve safe one-item/explicit-list-only behavior: the roles
            // determining the destination and scope must not be permuted.
            require(token["share"]=="pwd_id" && token["passcode"]=="passcode" && token["visitLimit"]=="support_visit_limit_private_share" &&
                save["ids"]=="fid_list" && save["tokens"]=="fid_token_list" && save["share"]=="pwd_id" &&
                save["token"]=="stoken" && save["parent"]=="pdir_fid" && save["target"]=="to_pdir_fid" &&
                save["all"]=="pdir_save_all" && save["exclude"]=="exclude_fids" && save["scene"]=="scene")
            val fields=strings(j.getJSONObject("fields"))
            require(fields.keys==setOf("data","shareToken","rows","id","name","directory","itemToken","metadata","total",
                "taskId","taskState","saveResult","savedIds","code") && fields.values.all(role::matches))
            val password=codes(j,"passwordCodes"); val expired=codes(j,"expiredCodes")
            require(password.intersect(expired).isEmpty())
            val stateJson=j.getJSONObject("taskStates")
            val states=stateJson.keys().asSequence().associateWith { k ->
                require(stateJson.get(k) is String); QuarkTransferState.valueOf(stateJson.getString(k))
            }
            require(states.size==4 && states.keys.all { it.toIntOrNull()!=null } &&
                states.values.toSet()==setOf(QuarkTransferState.PENDING,QuarkTransferState.RUNNING,QuarkTransferState.DONE,QuarkTransferState.FAILED))
            val size=j.getInt("pageSize");val pages=j.getInt("maxPage");val batch=j.getInt("maxBatch")
            require(size in 1..50 && pages in 1..1000 && batch in 1..200)
            val visit=j.getBoolean("visitLimit");val all=j.getBoolean("saveAll");val scene=j.getString("scene")
            require(visit && !all && scene=="link") // explicit-list transfer scope
            return DriveTransferProtocol(endpoints,queries,token,save,visit,all,scene,fields,password,expired,states,size,pages,batch)
        }
    }

    fun url(operation: String, args: Map<String,String> = emptyMap()): URL =
        URL(endpoints.getValue(operation)+"?"+queries.getValue(operation).entries.joinToString("&") { (key,value) ->
            key+"="+URLEncoder.encode(args[value] ?: value,"UTF-8")
        })
    fun tokenBody(ref: QuarkShareRef): JSONObject = JSONObject()
        .put(tokenFields.getValue("share"),ref.shareId)
        .put(tokenFields.getValue("passcode"),ref.passcode)
        .put(tokenFields.getValue("visitLimit"),visitLimit)
    fun saveBody(ref: QuarkShareRef, token: String, parent: String, items: List<QuarkShareEntry>, target: String): JSONObject =
        JSONObject().put(saveFields.getValue("ids"),JSONArray(items.map { it.fid }))
            .put(saveFields.getValue("tokens"),JSONArray(items.map { it.token }))
            .put(saveFields.getValue("share"),ref.shareId).put(saveFields.getValue("token"),token)
            .put(saveFields.getValue("parent"),parent).put(saveFields.getValue("target"),target)
            .put(saveFields.getValue("all"),saveAll).put(saveFields.getValue("exclude"),JSONArray())
            .put(saveFields.getValue("scene"),scene)

    fun field(role: String)=fields.getValue(role)
    fun data(response: JSONObject): JSONObject =
        response.optJSONObject(field("data")) ?: throw QuarkTransferError(QuarkTransferError.Reason.FORMAT)
}
