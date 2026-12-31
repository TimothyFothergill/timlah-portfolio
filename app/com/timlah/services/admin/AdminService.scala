package com.timlah.services.admin

import com.timlah.models.admin.AdminLoginDetails
import com.timlah.repositories.BlogPostRepository
import javax.inject.Inject
import scala.concurrent.{ExecutionContext, Future}
import org.mindrot.jbcrypt.BCrypt

import scala.concurrent.Await
import scala.concurrent.duration._
import java.security.SecureRandom
import com.timlah.models.admin.NewBlogPostForm
import com.timlah.models.{BlogPost, StoredBlogPost, BlogTag, Author}

class AdminService @Inject() (
    blogService: BlogPostRepository
)(implicit val ec: ExecutionContext) {
  def checkUserDetails(adminLogin: AdminLoginDetails): Boolean = {
    val users: Future[Seq[AdminLoginDetails]] = blogService.getAllUsers
    val futureUsers                           = Await.result(users, 3.seconds)
    if (futureUsers.head.username == adminLogin.username) {
      BCrypt.checkpw(adminLogin.password, futureUsers.head.password)
    } else {
      false
    }
  }

  def getOrCreateBlogTag(tagName: String): Future[BlogTag] = blogService.getBlogTagByName(tagName).flatMap {
    case Some(blogTag) => Future.successful(blogTag)
    case None => blogService.insertBlogTagByName(tagName).map(_.id).map(id => BlogTag(id, tagName))
  }

  def addNewBlogPostToDatabase(data: NewBlogPostForm): Future[Unit] = {
    val latestBlogPost   = blogService.getLatestBlogPost
    val latestBlogPostId =
      Await.result(latestBlogPost.map(i => i.id), 2.seconds)
    val blogPostId = latestBlogPostId + 1

    val blogPost: StoredBlogPost = StoredBlogPost(
      blogPostId,
      Author.authorDefault,
      None,
      data.title,
      data.slug,
      data.content,
      data.date
    )

    for {
      _ <- Future.successful(blogService.insertBlogPost(blogPost))
      tags <- data.tags match {
        case Some(tagNames) => Future.sequence(tagNames.map(tagName => getOrCreateBlogTag(tagName)))
        case None => Future.successful(Seq.empty)
      }
      _ <- Future.sequence(tags.map(tag => blogService.insertPostTag(blogPostId, tag.id)))
    } yield ()
  }

  def dropBlogPostInDatabase(id: Int) = {
    blogService.dropBlogPost(id)
  }

  def editBlogPostInDatabase(data: NewBlogPostForm, id: Int) = {
    val tags = data.tags match {
      case Some(tagNames) => Some(tagNames.map(tagName => getOrCreateBlogTag(tagName)).toList)
      case None           => None
    }
    val currentBlogPost = blogService.getBlogEntryById(id)
    currentBlogPost.map { blogPost =>
      val storedBlogPost: StoredBlogPost = StoredBlogPost(
        id,
        Author.authorDefault,
        None,
        data.title,
        data.slug,
        data.content,
        "" // we're not updating dates for now
      )
      blogService.updateBlogPost(storedBlogPost)
    }
  }
}
