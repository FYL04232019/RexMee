package com.rexmee.app.core

/** Existing authorized create/rename entry points. Protocol and one-shot
 * transport are provided by the currently installed official drive package. */
object QuarkMovieOrganizer {
    internal fun createOne(parent: String, name: String, cookie: String?, agent: String?) {
        DriveMutationHost.session().create(parent,name,cookie,agent)
    }

    internal fun renameOne(fid: String, name: String, cookie: String?, agent: String?) {
        DriveMutationHost.session().rename(fid,name,cookie,agent)
    }
}
