package com.timlah.models

import akka.http.scaladsl.model.DateTime
import play.api.libs.json._

case class BlogPost(
    id: Int,
    author: Author,
    coauthor: Option[Author],
    title: String,
    slug: String,
    content: String,
    date: DateTime,
    tags: Option[List[BlogTag]]
)

object BlogPost {
  implicit val dateTimeFormat: OFormat[DateTime] = Json.format[DateTime]

  def toDate(dateTime: DateTime): String = {
    Json.stringify(Json.toJson(dateTime))
  }

  def toStoredBlogPost(blogPost: BlogPost): StoredBlogPost = {
    StoredBlogPost(
      id = blogPost.id,
      author = blogPost.author,
      coauthor = blogPost.coauthor,
      title = blogPost.title,
      slug = blogPost.slug,
      content = blogPost.content,
      date = toDate(blogPost.date)
    )
  }
}

case class StoredBlogPost(
    id: Int,
    author: Author,
    coauthor: Option[Author],
    title: String,
    slug: String,
    content: String,
    date: String
)

object StoredBlogPost {
  implicit val dateTimeFormat: OFormat[DateTime] = Json.format[DateTime]

  def toDate(storedDate: String): DateTime = {
    Json.parse(storedDate).as[DateTime]
  }

  def fromDate(dateTime: DateTime): String = {
    Json.stringify(Json.toJson(dateTime))
  }

  def toBlogPost(storedBlogPost: StoredBlogPost): BlogPost = {
    BlogPost(
      id = storedBlogPost.id,
      author = storedBlogPost.author,
      coauthor = storedBlogPost.coauthor,
      title = storedBlogPost.title,
      slug = storedBlogPost.slug,
      content = storedBlogPost.content,
      date = toDate(storedBlogPost.date),
      tags = None
    )
  }
}

case class BlogTag(
  id: Int,
  name: String
)

object BlogTag {
  implicit val blogTagFormat: OFormat[BlogTag] = Json.format[BlogTag]
  implicit val blogTagDefault: BlogTag         = BlogTag(1, "general")
}

case class BlogPostTag(
  blogPostId: Int,
  blogTagId: Int
)

object BlogPostTag {
  implicit val blogPostTagFormat: OFormat[BlogPostTag] = Json.format[BlogPostTag]
}
