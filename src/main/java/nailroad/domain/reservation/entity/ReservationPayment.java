package nailroad.domain.reservation.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.time.LocalDateTime;
import lombok.AccessLevel;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

@Getter
@Entity
@Table(name = "reservation_payment")
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ReservationPayment {

	@Id
	@Column(name = "reservation_id")
	private Long id;

	@MapsId
	@OneToOne(fetch = FetchType.LAZY, optional = false)
	@JoinColumn(name = "reservation_id", nullable = false)
	private Reservation reservation;

	@Column(name = "deposit_price", nullable = false)
	private Integer depositPrice;

	@Column(name = "deposit_due_at", nullable = false)
	private LocalDateTime depositDueAt;

	@Column(name = "deposited_at")
	private LocalDateTime depositedAt;

	@Column(name = "deposit_verified_at")
	private LocalDateTime depositVerifiedAt;

	@Column(name = "fee_price")
	private Integer feePrice;

	@Column(name = "payment_price")
	private Integer paymentPrice;

	@Column(name = "paid_at")
	private LocalDateTime paidAt;

	/** 고객이 취소하면서 입력한 환불 계좌. 환불을 마치면 지운다. 관리자가 취소했거나 자동 취소된 예약은 비어 있다. */
	@Column(name = "refund_bank_name", length = 50)
	private String refundBankName;

	@Column(name = "refund_account_number", length = 20)
	private String refundAccountNumber;

	@Column(name = "refund_account_holder", length = 30)
	private String refundAccountHolder;

	@Column(name = "refunded_at")
	private LocalDateTime refundedAt;

	@Builder
	public ReservationPayment(Reservation reservation, Integer depositPrice, LocalDateTime depositDueAt) {
		this.reservation = reservation;
		this.depositPrice = depositPrice;
		this.depositDueAt = depositDueAt;
	}

	/** 관리자가 고객의 입금을 확인하고 사장님께 송금한 기록을 남긴다. 정산액은 예약금에서 수수료를 뺀 금액이다. */
	public void verifyDeposit(int feePrice, LocalDateTime verifiedAt) {
		this.depositVerifiedAt = verifiedAt;
		this.feePrice = feePrice;
		this.paymentPrice = depositPrice - feePrice;
		this.paidAt = verifiedAt;
	}

	/** 고객이 취소하면서 예약금을 돌려받을 계좌를 남긴다. */
	public void registerRefundAccount(String bankName, String accountNumber, String accountHolder) {
		this.refundBankName = bankName;
		this.refundAccountNumber = accountNumber;
		this.refundAccountHolder = accountHolder;
	}

	/** 운영팀이 고객에게 예약금을 돌려줬다. 다 쓴 환불 계좌는 지운다. */
	public void completeRefund(LocalDateTime refundedAt) {
		this.refundedAt = refundedAt;
		this.refundBankName = null;
		this.refundAccountNumber = null;
		this.refundAccountHolder = null;
	}
}
