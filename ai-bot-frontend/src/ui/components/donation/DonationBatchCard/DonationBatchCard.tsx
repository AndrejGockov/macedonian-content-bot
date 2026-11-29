import { Button, Card, CardActions, CardContent, Chip, Typography } from '@mui/material';
import type { DonationBatchResponse } from '../../../../api/types/donation.ts';
import useDonations from '../../../../hooks/useDonations.ts';

interface DonationBatchCardProps {
  batch: DonationBatchResponse;
}

const statusColor = {
  DRAFT: 'default',
  APPROVED: 'info',
  SUBMITTED: 'warning',
  ACCEPTED: 'success',
  REJECTED: 'error',
  FAILED: 'error'
} as const;

const DonationBatchCard = ({ batch }: DonationBatchCardProps) => {
  const { onApprove, onSubmit } = useDonations();

  return (
      <Card>
        <CardContent>
          <Typography variant='h6'>Batch #{batch.id}</Typography>
          <Chip label={batch.status} size='small' color={statusColor[batch.status]}/>
          <Typography variant='body2' color='text.secondary' sx={{ mt: 1 }}>
            {batch.postIds.length} post(s)
          </Typography>
          {batch.vezilkaReference && (
              <Typography variant='caption' color='text.secondary' sx={{ display: 'block' }}>
                Vezilka ref: {batch.vezilkaReference}
              </Typography>
          )}
          {batch.submittedAt && (
              <Typography variant='caption' color='text.secondary' sx={{ display: 'block' }}>
                Submitted: {new Date(batch.submittedAt).toLocaleString()}
              </Typography>
          )}
        </CardContent>
        <CardActions>
          <Button size='small' disabled={batch.status !== 'DRAFT'} onClick={() => onApprove(batch.id)}>
            Approve
          </Button>
          <Button size='small' disabled={batch.status !== 'APPROVED'} onClick={() => onSubmit(batch.id)}>
            Submit to Vezilka
          </Button>
        </CardActions>
      </Card>
  );
};

export default DonationBatchCard;