package bir.app.api;

import bir.app.api.dto.BankMetadataResponse;
import bir.app.api.dto.StatsProjections;
import bir.app.api.entity.AnswerOption;
import bir.app.api.entity.AnswerProposal;
import bir.app.api.entity.AppUser;
import bir.app.api.entity.ExamType;
import bir.app.api.entity.FreeSession;
import bir.app.api.entity.MockExam;
import bir.app.api.entity.MockExamAttempt;
import bir.app.api.entity.MockExamAttemptItem;
import bir.app.api.entity.MockExamAttemptItemOption;
import bir.app.api.entity.MockExamQuestion;
import bir.app.api.entity.ProposalSource;
import bir.app.api.entity.ProposalStatus;
import bir.app.api.entity.Question;
import bir.app.api.entity.QuestionLearningStatus;
import bir.app.api.entity.ReviewSession;
import bir.app.api.entity.ReviewSessionItem;
import bir.app.api.entity.SessionItem;
import bir.app.api.entity.UserQuestionStatus;
import bir.app.api.entity.UserRole;
import io.micronaut.core.annotation.TypeHint;
import io.micronaut.core.annotation.TypeHint.AccessType;
import io.micronaut.runtime.Micronaut;
import org.hibernate.dialect.PostgreSQLDialect;

@TypeHint(
        value = {
                PostgreSQLDialect.class,
                String[].class,
                AnswerOption.class,
                AnswerProposal.class,
                AppUser.class,
                ExamType.class,
                FreeSession.class,
                MockExam.class,
                MockExamAttempt.class,
                MockExamAttemptItem.class,
                MockExamAttemptItemOption.class,
                MockExamQuestion.class,
                ProposalSource.class,
                ProposalStatus.class,
                Question.class,
                QuestionLearningStatus.class,
                ReviewSession.class,
                ReviewSessionItem.class,
                SessionItem.class,
                UserQuestionStatus.class,
                UserRole.class,
                BankMetadataResponse.class,
                StatsProjections.CategoryAggregate.class,
                StatsProjections.UserAggregate.class,
                StatsProjections.ExamTypeAggregate.class,
                StatsProjections.CountAggregate.class
        },
        accessType = {
                AccessType.ALL_PUBLIC,
                AccessType.ALL_DECLARED_CONSTRUCTORS,
                AccessType.ALL_DECLARED_FIELDS,
                AccessType.ALL_DECLARED_METHODS
        }
)
public class BirAppApi {
    public static void main(String[] args) {
        Micronaut.run(BirAppApi.class, args);
    }
}
