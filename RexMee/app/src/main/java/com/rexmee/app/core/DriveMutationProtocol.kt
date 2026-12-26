package com.rexmee.app.core

import org.json.JSONArray
import org.json.JSONObject
import java.net.URI
import java.net.URL
import java.net.URLEncoder

/** Catalog-authenticated file/directory operations. Independent fixed security
 * boundaries admit only these reviewed single-item mutations, never arbitrary
 * URLs, arbitrary bodies, permanent deletion or file-content acquisition. */
data class DriveMutationProtocol private constructor(
    val endpoints: Map<String,String>, val queries: Map<String,Map<String,String>>,
    val fields: Map<String,String>, val createPath: String, val createLock: Boolean,
    val moveAction: Int, val trashAction: Int,
    val responseFields: Map<String,String>
) {
    companion object {
        private val paths = mapOf("create" to "/1/clouddrive/file",
            "move" to "/1/clouddrive/file/move", "rename" to "/1/clouddrive/file/rename",
            "trash" to "/1/clouddrive/file/delete", "replaceRename" to "/1/clouddrive/file/rename")
        private val role = Regex("[A-Za-z_][A-Za-z0-9_]{0,63}")
        private val scalar = Regex("[A-Za-z0-9_:.-]{0,64}")
        private fun strings(obj: JSONObject): Map<String,String> =
            obj.keys().asSequence().associateWith { k ->
                require(role.matches(k) && obj.get(k) is String)
                obj.getString(k)
            }

        fun parse(j: JSONObject): DriveMutationProtocol {
            require(j.keys().asSequence().toSet()==setOf("version","endpoints","queries","fields",
                "createPath","createLock","moveAction","trashAction","responseFields") && j.getInt("version")==1) {
                "网盘写入协议不兼容"
            }
            val endpoints=strings(j.getJSONObject("endpoints"))
            require(endpoints.keys==paths.keys)
            endpoints.forEach { (k,v) ->
                val u=URI(v)
                require(u.scheme=="https" && u.host=="drive-pc.quark.cn" && u.port==-1 &&
                    u.userInfo==null && u.rawPath==paths.getValue(k) && u.rawQuery==null && u.rawFragment==null)
            }
            val q=j.getJSONObject("queries")
            require(q.keys().asSequence().toSet()==paths.keys)
            val queries=paths.keys.associateWith { k ->
                val query=strings(q.getJSONObject(k))
                val allowed=if(k in setOf("trash","replaceRename")) setOf("pr","fr","uc_param_str") else setOf("pr","fr")
                require(query.keys==allowed && query.values.all(scalar::matches) &&
                    query["pr"]=="ucpro" && query["fr"]=="pc" && (query["uc_param_str"] ?: "")=="")
                query
            }
            val fields=strings(j.getJSONObject("fields"))
            // Independently admit only the reviewed semantics and single-item payload.
            require(fields==mapOf("parent" to "pdir_fid","name" to "file_name","path" to "dir_path",
                "lock" to "dir_init_lock","id" to "fid","action" to "action_type",
                "target" to "to_pdir_fid","ids" to "filelist","exclude" to "exclude_fids"))
            val path=j.getString("createPath");val lock=j.getBoolean("createLock")
            val move=j.getInt("moveAction");val trash=j.getInt("trashAction")
            require(path.isEmpty() && !lock && move==1 && trash==2)
            val response=strings(j.getJSONObject("responseFields"))
            require(response.keys==setOf("code","data","taskId") && response.values.all(role::matches))
            return DriveMutationProtocol(endpoints,queries,fields,path,lock,move,trash,response)
        }
    }

    internal fun url(operation: String): URL =
        URL(endpoints.getValue(operation)+"?"+queries.getValue(operation).entries.joinToString("&") {
            (key,value) -> key+"="+URLEncoder.encode(value,"UTF-8")
        })
    private fun field(role: String)=fields.getValue(role)
    private fun validName(name:String)=name.isNotBlank() && name.length<=1024 &&
        name !in setOf(".","..") && name.none { it=='/' || it=='\\' || it.code<32 }

    internal fun create(parent:String,name:String):JSONObject {
        require(QuarkDriveBrowser.validFolderId(parent) && validName(name))
        return JSONObject().put(field("parent"),parent).put(field("name"),name)
            .put(field("path"),createPath).put(field("lock"),createLock)
    }
    internal fun rename(fid:String,name:String):JSONObject {
        require(QuarkDriveBrowser.validFolderId(fid) && fid!="0" && validName(name))
        return JSONObject().put(field("id"),fid).put(field("name"),name)
    }
    internal fun move(fid:String,target:String):JSONObject {
        require(QuarkDriveBrowser.validFolderId(fid) && fid!="0" &&
            QuarkDriveBrowser.validFolderId(target) && target!="0" && fid!=target)
        return JSONObject().put(field("action"),moveAction).put(field("target"),target)
            .put(field("ids"),JSONArray().put(fid)).put(field("exclude"),JSONArray())
    }
    internal fun trash(fid:String):JSONObject {
        require(QuarkDriveBrowser.validFolderId(fid) && fid!="0")
        return JSONObject().put(field("action"),trashAction).put(field("ids"),JSONArray().put(fid))
            .put(field("exclude"),JSONArray())
    }
    internal fun parseTask(response:JSONObject, successCode:String):String? {
        check(response.opt(responseFields.getValue("code"))?.toString()==successCode) {
            "写入接口未明确确认，请核实网盘现状"
        }
        return response.optJSONObject(responseFields.getValue("data"))?.optString(responseFields.getValue("taskId"))
            ?.takeIf { QuarkDriveBrowser.validFolderId(it) }
    }
}
