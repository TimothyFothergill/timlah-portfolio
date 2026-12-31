package com.timlah.repositories

import akka.http.scaladsl.model.DateTime
import com.timlah.models.{Author, BlogPost, BlogTag, BlogPostTag}
import com.timlah.models.admin.AdminLoginDetails
import play.api.db.slick.{DatabaseConfigProvider, HasDatabaseConfigProvider}
import play.api.libs.json._
import slick.ast.BaseTypedType
import slick.jdbc.{JdbcProfile, JdbcType}
import slick.jdbc.PostgresProfile.api._
import slick.lifted.Tag

import scala.concurrent.Await
import scala.concurrent.duration._
import scala.language.postfixOps

import scala.concurrent.{ExecutionContext, Future}
import javax.inject.Inject
import com.timlah.models.StoredBlogPost

class BlogPostRepository @Inject() (
    protected val dbConfigProvider: DatabaseConfigProvider
)(implicit
    executionContext: ExecutionContext
) extends HasDatabaseConfigProvider[JdbcProfile] {

  def getAllUsers: Future[Seq[AdminLoginDetails]] = {
    val userDetailsTable = TableQuery[AdminLoginTable]
    val query: Query[AdminLoginTable, AdminLoginDetails, Seq] = userDetailsTable
    db.run[Seq[AdminLoginDetails]](query.result)
  }

  def checkUserDetails(adminForm: AdminLoginDetails): Future[Boolean] = {
    val userDetailsTable = TableQuery[AdminLoginTable]
    val query: Query[AdminLoginTable, AdminLoginDetails, Seq] =
      userDetailsTable.filter(_.username === adminForm.username)
    val queryResult: Future[Seq[AdminLoginDetails]] =
      db.run[Seq[AdminLoginDetails]](query.result)
    for {
      userDetails: Seq[AdminLoginDetails] <- queryResult
      user = userDetails.head
    } yield user.password == adminForm.password
  }

  def insertBlogPost(blogPost: StoredBlogPost) = {
    val blogPostsTable = TableQuery[StoredBlogPostTable]
    val insertBlogPost = blogPostsTable += blogPost
    db.run(insertBlogPost)
  }

  def updateBlogPost(blogPost: StoredBlogPost) = {
    val blogPosts = TableQuery[StoredBlogPostTable]
    val query     =
      blogPosts
        .filter(_.id === blogPost.id)
        .map(x => (x.title, x.slug, x.content))
        .update((blogPost.title, blogPost.slug, blogPost.content))
    db.run(query)
  }

  def dropBlogPost(id: Int) = {
    val blogPosts = TableQuery[StoredBlogPostTable]
    val query     = blogPosts.filter(_.id === id).delete
    db.run(query)
  }

  def getAllBlogPosts: Future[Seq[BlogPost]] = {
    val blogPostsTable = TableQuery[StoredBlogPostTable]
    for {
      storedPosts <- db.run(blogPostsTable.result)
      posts = storedPosts.map(StoredBlogPost.toBlogPost)
      taggedPosts <- Future.sequence(posts.map { post =>
        getBlogTagsByPostId(post.id).map(tags => Some(post.copy(tags = Some(tags.toList))))
      })
    } yield taggedPosts.flatten
  }

  def insertBlogTagByName(blogTagName: String): Future[BlogTag] = {
    val blogTags = TableQuery[BlogTagTable]
    for {
      _ <- db.run(blogTags.filter(_.name === blogTagName).delete)
      allTags <- db.run(blogTags.result)
      newId = (allTags.map(_.id) ++ Seq(0)).max + 1
      newBlogTag = BlogTag(newId, blogTagName)
      _ <- db.run(blogTags += newBlogTag)
    } yield newBlogTag
  }

  def getAllBlogTags: Future[Seq[BlogTag]] = {
    val blogTags                                   = TableQuery[BlogTagTable]
    val query: Query[BlogTagTable, BlogTag, Seq]   = blogTags
    db.run[Seq[BlogTag]](query.result)
  }

  def getBlogTagsCount: Future[Int]       = { getAllBlogTags.map(_.size) }

  def getBlogTagById(id: Int): Future[Option[BlogTag]] = {
    val blogTags                                  = TableQuery[BlogTagTable]
    val query: Query[BlogTagTable, BlogTag, Seq]  =
      blogTags.filter(_.id === id)
    val queryResult: Future[Seq[BlogTag]] = db.run[Seq[BlogTag]](query.result)
    for {
      tags: Seq[BlogTag] <- queryResult
      tag = tags.headOption
    } yield tag
  }

  def getBlogTagByName(tagName: String): Future[Option[BlogTag]] = {
    val blogTags                                  = TableQuery[BlogTagTable]
    val query: Query[BlogTagTable, BlogTag, Seq]  =
      blogTags.filter(_.name === tagName)
    val queryResult: Future[Seq[BlogTag]] = db.run[Seq[BlogTag]](query.result)
    for {
      tags: Seq[BlogTag] <- queryResult
      tag = tags.headOption
    } yield tag
  }

  def insertPostTag(blogPostId: Int, blogTagId: Int) = {
    val blogPostTags = TableQuery[BlogPostTagTable]
    val newBlogPostTag = BlogPostTag(blogPostId, blogTagId)
    val insertBlogPostTag = blogPostTags += newBlogPostTag
    db.run(insertBlogPostTag)
  }

  def getAllBlogPostTags: Future[Seq[BlogPostTag]] = {
    val blogPostTags                                       = TableQuery[BlogPostTagTable]
    val query: Query[BlogPostTagTable, BlogPostTag, Seq]   = blogPostTags
    db.run[Seq[BlogPostTag]](query.result)
  }

  def getBlogPostTagsCount: Future[Int]       = { getAllBlogPostTags.map(_.size) }

  def getBlogEntriesByTagName(tagName: String): Future[Seq[BlogPost]] = {
    val blogTagsTable           = TableQuery[BlogTagTable]
    db.run(blogTagsTable.filter(_.name === tagName).result).flatMap { tags =>
      tags.headOption match {
        case Some(tag) => getBlogEntriesByTagId(tag.id)
        case None      => Future.successful(Seq.empty)
      }
    }
  }

  def getBlogEntriesByTagId(tagId: Int): Future[Seq[BlogPost]] = {
    val blogPostsTable      = TableQuery[StoredBlogPostTable]
    val blogPostTagsTable   = TableQuery[BlogPostTagTable]

    val postQuery: Query[(StoredBlogPostTable, BlogPostTagTable), (StoredBlogPost, BlogPostTag), Seq] =
      blogPostsTable.join(blogPostTagsTable).on(_.id === _.blogPostId)

    for {
      storedPosts <- db.run(postQuery.filter(_._2.blogTagId === tagId).map(_._1).result)
      posts = storedPosts.map(StoredBlogPost.toBlogPost)
      taggedPosts <- Future.sequence(posts.map { post =>
        getBlogTagsByPostId(post.id).map(tags => Some(post.copy(tags = Some(tags.toList))))
      })
    } yield taggedPosts.flatten
  }

  def getBlogTagsByPostId(postId: Int): Future[Seq[BlogTag]] = {
    val blogPostTagsTable     = TableQuery[BlogPostTagTable]
    val blogTagsTable         = TableQuery[BlogTagTable]

    val query: Query[(BlogPostTagTable, BlogTagTable), (BlogPostTag, BlogTag), Seq] =
      blogPostTagsTable.join(blogTagsTable).on(_.blogTagId === _.id)
    db.run(query.filter(_._1.blogPostId === postId).map(_._2).result)
  }

  def getBlogEntryById(id: Int): Future[Option[BlogPost]] = {
    for {
      storedOpt <- db.run(TableQuery[StoredBlogPostTable].filter(_.id === id).result.headOption)
      postOpt = storedOpt.map(StoredBlogPost.toBlogPost)
      tags <- getBlogTagsByPostId(id)
    } yield postOpt.map(p => p.copy(tags = Some(tags.toList)))
  }

  def getBlogEntryBySlug(slug: String): Future[Option[BlogPost]] = {
    for {
      storedOpt <- db.run(TableQuery[StoredBlogPostTable].filter(_.slug === slug).result.headOption)
      postOpt = storedOpt.map(StoredBlogPost.toBlogPost)
      tags <- getBlogTagsByPostId(postOpt.get.id)
    } yield postOpt.map(p => p.copy(tags = Some(tags.toList)))
  }

  def getBlogPostCount: Future[Int]       = { getAllBlogPosts.map(_.size) }
  def getLatestBlogPost: Future[StoredBlogPost] = {
    val blogPosts                                  = TableQuery[StoredBlogPostTable]
    val query: Query[StoredBlogPostTable, StoredBlogPost, Seq] = blogPosts
    val queryResult: Future[Seq[StoredBlogPost]] = db.run[Seq[StoredBlogPost]](query.result)
    queryResult.map(_.maxBy(_.id))
  }
}

class StoredBlogPostTable(tag: Tag)
    extends Table[StoredBlogPost](tag, sys.env.getOrElse("ACTIVE_TABLE", "")) {

  implicit val configColumnType: JdbcType[Author] with BaseTypedType[Author] =
    MappedColumnType.base[Author, String](
      author => Json.stringify(Json.toJson(author)),
      column => Json.parse(column).as[Author]
    )

  override def * = (id, author, coauthor, title, slug, content, date) <> (
    (StoredBlogPost.apply _).tupled,
    StoredBlogPost.unapply
  )
  val id: Rep[Int]                      = column[Int]("id", O.AutoInc, O.PrimaryKey)
  val author: Rep[Author]               = column[Author]("author")
  val coauthor: Rep[Option[Author]]     = column[Option[Author]]("coauthor")
  val title: Rep[String]                = column[String]("title")
  val slug: Rep[String]                 = column[String]("slug")
  val content: Rep[String]              = column[String]("content")
  val date: Rep[String]                 = column[String]("date")
}

class BlogTagTable(tag: Tag)
    extends Table[BlogTag](
      tag,
      sys.env.getOrElse("TAG_TABLE", "tags")
    ) {

  override def * = (id, name) <> (
    (BlogTag.apply _).tupled,
    BlogTag.unapply
  )
  val id  : Rep[Int]    = column[Int]("id", O.AutoInc, O.PrimaryKey)
  val name: Rep[String] = column[String]("name")
}

class BlogPostTagTable(tag: Tag)
  extends Table[BlogPostTag](
    tag,
    sys.env.getOrElse("BLOG_POST_TAG_TABLE", "blog_post_tags")
  ) {

  override def * = (blogPostId, blogTagId) <> (
    (BlogPostTag.apply _).tupled,
    BlogPostTag.unapply
  )
  val blogPostId  : Rep[Int]    = column[Int]("blog_post_id")
  val blogTagId   : Rep[Int]    = column[Int]("blog_tag_id")
}

class AdminLoginTable(tag: Tag)
    extends Table[AdminLoginDetails](
      tag,
      sys.env.getOrElse("USER_TABLE", "user")
    ) {

  override def * = (username, password) <> (
    (AdminLoginDetails.apply _).tupled,
    AdminLoginDetails.unapply
  )
  val username: Rep[String] = column[String]("username")
  val password: Rep[String] = column[String]("password")
}
